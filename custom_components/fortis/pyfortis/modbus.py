"""Minimal Modbus PDU / RTU / TCP framing used by every transport.

Only the function codes needed by Afore inverters are implemented:
0x03 (read holding), 0x04 (read input), 0x06 (write single), 0x10 (write multiple).
"""

from __future__ import annotations

import struct

READ_HOLDING = 0x03
READ_INPUT = 0x04
WRITE_SINGLE = 0x06
WRITE_MULTIPLE = 0x10

READ_CODES = (READ_HOLDING, READ_INPUT)
WRITE_CODES = (WRITE_SINGLE, WRITE_MULTIPLE)

MAX_READ_COUNT = 125
MAX_WRITE_COUNT = 123

EXCEPTION_NAMES = {
    0x01: "Illegal function",
    0x02: "Illegal data address",
    0x03: "Illegal data value",
    0x04: "Slave device failure",
    0x05: "Acknowledge",
    0x06: "Slave device busy",
    0x08: "Memory parity error",
    0x0A: "Gateway path unavailable",
    0x0B: "Gateway target device failed to respond",
}


class ModbusError(Exception):
    """Generic framing / protocol error."""


class ModbusExceptionResponse(ModbusError):
    """The device answered with a Modbus exception."""

    def __init__(self, function: int, code: int) -> None:
        self.function = function
        self.code = code
        super().__init__(
            f"Modbus exception 0x{code:02X} ({EXCEPTION_NAMES.get(code, 'Unknown')}) for function 0x{function:02X}"
        )


def _build_crc_table() -> list[int]:
    table = []
    for i in range(256):
        crc = i
        for _ in range(8):
            crc = (crc >> 1) ^ 0xA001 if crc & 1 else crc >> 1
        table.append(crc)
    return table


_CRC_TABLE = _build_crc_table()


def crc16(data: bytes) -> bytes:
    """Modbus CRC16, returned little endian as transmitted on the wire."""
    crc = 0xFFFF
    for b in data:
        crc = (crc >> 8) ^ _CRC_TABLE[(crc ^ b) & 0xFF]
    return struct.pack("<H", crc)


# --- PDU -----------------------------------------------------------------


def build_read_pdu(function: int, address: int, count: int) -> bytes:
    if function not in READ_CODES:
        raise ValueError(f"Unsupported read function 0x{function:02X}")
    if not 1 <= count <= MAX_READ_COUNT:
        raise ValueError(f"Invalid register count {count}")
    return struct.pack(">BHH", function, address, count)


def build_write_pdu(address: int, values: list[int], function: int | None = None) -> bytes:
    if not values:
        raise ValueError("Nothing to write")
    if function is None:
        function = WRITE_SINGLE if len(values) == 1 else WRITE_MULTIPLE
    if function == WRITE_SINGLE:
        if len(values) != 1:
            raise ValueError("Function 0x06 writes exactly one register")
        return struct.pack(">BHH", WRITE_SINGLE, address, values[0] & 0xFFFF)
    if function == WRITE_MULTIPLE:
        if len(values) > MAX_WRITE_COUNT:
            raise ValueError("Too many registers")
        return struct.pack(">BHHB", WRITE_MULTIPLE, address, len(values), len(values) * 2) + b"".join(
            struct.pack(">H", v & 0xFFFF) for v in values
        )
    raise ValueError(f"Unsupported write function 0x{function:02X}")


def parse_response_pdu(request_pdu: bytes, response_pdu: bytes) -> list[int]:
    """Validate a response PDU against its request and return the register values."""
    if not response_pdu:
        raise ModbusError("Empty response")
    function = request_pdu[0]
    if response_pdu[0] == function | 0x80:
        raise ModbusExceptionResponse(function, response_pdu[1] if len(response_pdu) > 1 else 0)
    if response_pdu[0] != function:
        raise ModbusError(f"Unexpected function 0x{response_pdu[0]:02X} (expected 0x{function:02X})")
    if function in READ_CODES:
        count = struct.unpack(">H", request_pdu[3:5])[0]
        byte_count = response_pdu[1]
        if byte_count != count * 2 or len(response_pdu) < 2 + byte_count:
            raise ModbusError(f"Unexpected byte count {byte_count} for {count} registers")
        return list(struct.unpack(f">{count}H", response_pdu[2 : 2 + byte_count]))
    if function in WRITE_CODES:
        if response_pdu[1:5] != request_pdu[1:5]:
            raise ModbusError("Write echo mismatch")
        return []
    raise ModbusError(f"Unsupported function 0x{function:02X}")


def expected_response_length(pdu_head: bytes) -> int | None:
    """Total PDU length given its first two bytes (function, first data byte)."""
    function = pdu_head[0]
    if function & 0x80:
        return 2
    if function in READ_CODES:
        return 2 + pdu_head[1]
    if function in WRITE_CODES:
        return 5
    return None


# --- RTU ADU -------------------------------------------------------------


def build_rtu_frame(slave: int, pdu: bytes) -> bytes:
    adu = bytes([slave]) + pdu
    return adu + crc16(adu)


def parse_rtu_frame(slave: int, frame: bytes) -> bytes:
    """Validate an RTU frame and return its PDU."""
    if len(frame) < 5:
        raise ModbusError(f"RTU frame too short: {frame.hex(' ')}")
    if crc16(frame[:-2]) != frame[-2:]:
        raise ModbusError(f"RTU CRC mismatch: {frame.hex(' ')}")
    if frame[0] != slave:
        raise ModbusError(f"RTU slave mismatch {frame[0]} != {slave}")
    return frame[1:-2]


# --- TCP ADU (MBAP) ------------------------------------------------------


def build_tcp_frame(transaction: int, unit: int, pdu: bytes) -> bytes:
    return struct.pack(">HHHB", transaction & 0xFFFF, 0, len(pdu) + 1, unit) + pdu


def parse_tcp_header(header: bytes) -> tuple[int, int, int]:
    """Return (transaction, remaining length incl. unit id, unit)."""
    transaction, protocol, length, unit = struct.unpack(">HHHB", header[:7])
    if protocol != 0:
        raise ModbusError(f"Unexpected MBAP protocol id {protocol}")
    return transaction, length, unit
