"""Solarman V5 framing (Wi-Fi / LAN data loggers, TCP port 8899).

Frame layout and the logger quirks handled here (unsolicited heartbeat/data
frames that must be acknowledged, short exception frames, "double CRC"
responses) follow pysolarman from ha-solarman:

    Copyright (c) 2024 David Rapan <david@rapan.cz> and Contributors
    MIT License - https://github.com/davidrapan/ha-solarman

See THIRD_PARTY_NOTICES.md at the repository root.
"""

from __future__ import annotations

import struct
import time

from .modbus import ModbusError, ModbusExceptionResponse, crc16

START = 0xA5
END = 0x15
CONTROL_SUFFIX = 0x10

CONTROL_HANDSHAKE = 0x41
CONTROL_DATA = 0x42
CONTROL_INFO = 0x43
CONTROL_REQUEST = 0x45
CONTROL_HEARTBEAT = 0x47
CONTROL_REPORT = 0x48
UNSOLICITED = (CONTROL_HANDSHAKE, CONTROL_DATA, CONTROL_INFO, CONTROL_HEARTBEAT, CONTROL_REPORT)

RESPONSE_OFFSET = 0x30  # response control code = request control code - 0x30
FRAME_TYPE_INVERTER = 0x02

HEADER_LEN = 11  # start(1) length(2) control(2) sequence(2) serial(4)
TRAILER_LEN = 2  # checksum(1) end(1)
RESPONSE_PAYLOAD_PREFIX = 14  # frame type(1) status(1) times(12)


class SolarmanFrameError(ModbusError):
    """Invalid Solarman V5 frame."""


def checksum(data: bytes) -> int:
    return sum(data) & 0xFF


def _header(length: int, control: int, sequence: int, serial: int) -> bytes:
    return struct.pack("<BHBBHI", START, length, CONTROL_SUFFIX, control, sequence & 0xFFFF, serial & 0xFFFFFFFF)


def _finish(frame: bytes) -> bytes:
    return frame + bytes([checksum(frame[1:]), END])


def build_request(serial: int, sequence: int, rtu_frame: bytes) -> bytes:
    """Wrap a Modbus RTU frame (slave + PDU + CRC) in a V5 request frame."""
    payload = bytes([FRAME_TYPE_INVERTER]) + b"\x00\x00" + b"\x00" * 12 + rtu_frame
    return _finish(_header(len(payload), CONTROL_REQUEST, sequence, serial) + payload)


def frame_length(head: bytes) -> int:
    """Total frame length from the first three bytes (start + payload length)."""
    if head[0] != START:
        raise SolarmanFrameError(f"Bad start byte: {head.hex(' ')}")
    return HEADER_LEN + struct.unpack("<H", head[1:3])[0] + TRAILER_LEN


def control_code(frame: bytes) -> int:
    return frame[4]


def frame_serial(frame: bytes) -> int:
    return struct.unpack("<I", frame[7:11])[0]


def validate(frame: bytes) -> None:
    if len(frame) < HEADER_LEN + TRAILER_LEN or frame[0] != START or frame[-1] != END:
        raise SolarmanFrameError(f"Malformed frame: {frame.hex(' ')}")
    if frame[-2] != checksum(frame[1:-2]):
        raise SolarmanFrameError("Invalid checksum")


def build_ack(frame: bytes) -> bytes:
    """Acknowledge an unsolicited logger frame (heartbeat, data, info ...)."""
    sequence = struct.unpack("<H", frame[5:7])[0]
    seq = ((sequence & 0xFF) + 1) & 0xFF | (sequence & 0xFF00)
    payload = b"\x00\x01" + struct.pack("<I", int(time.time())) + b"\x00" * 4
    return _finish(_header(len(payload), frame[4] - RESPONSE_OFFSET, seq, frame_serial(frame)) + payload)


def extract_rtu(frame: bytes, sequence: int) -> bytes:
    """Validate a V5 response and return the embedded Modbus RTU frame."""
    validate(frame)
    if control_code(frame) != CONTROL_REQUEST - RESPONSE_OFFSET:
        raise SolarmanFrameError(f"Unexpected control code 0x{control_code(frame):02X}")
    if frame[5] != sequence & 0xFF:
        raise SolarmanFrameError("Sequence number mismatch")
    rtu = frame[HEADER_LEN + RESPONSE_PAYLOAD_PREFIX : -TRAILER_LEN]
    if len(rtu) < 5:
        # Undocumented short form used by loggers to report a Modbus/logger error
        if rtu and rtu[0] in (0x01, 0x02, 0x03, 0x04, 0x05, 0x06):
            raise ModbusExceptionResponse(0, rtu[0])
        raise SolarmanFrameError(f"No Modbus frame in response (logger cannot reach the inverter?): {frame.hex(' ')}")
    # Some loggers append a second, zero CRC ("XX XX 00 00")
    if rtu.endswith(b"\x00\x00") and crc16(rtu[:-4]) == rtu[-4:-2]:
        rtu = rtu[:-2]
    return rtu
