import struct

import pytest
from pyfortis import solarman
from pyfortis.modbus import (
    ModbusError,
    ModbusExceptionResponse,
    build_read_pdu,
    build_rtu_frame,
    build_write_pdu,
    crc16,
    parse_response_pdu,
    parse_rtu_frame,
)


def test_crc16_known_vector():
    # Classic example: read 2 holding registers from slave 1 at 0
    assert build_rtu_frame(1, build_read_pdu(3, 0, 2)).hex() == "010300000002c40b"
    assert crc16(bytes.fromhex("0104000000")) == crc16(bytes.fromhex("0104000000"))


def test_parse_read_response():
    req = build_read_pdu(4, 500, 2)
    assert parse_response_pdu(req, bytes.fromhex("040400010002")) == [1, 2]


def test_exception_response():
    with pytest.raises(ModbusExceptionResponse) as err:
        parse_response_pdu(build_read_pdu(4, 9999, 1), bytes([0x84, 0x02]))
    assert err.value.code == 2


def test_write_pdus():
    assert build_write_pdu(2500, [1]).hex() == "0609c40001"
    assert build_write_pdu(206, [0, 9]).hex() == "1000ce00020400000009"


def test_rtu_roundtrip_and_crc_check():
    frame = build_rtu_frame(1, bytes.fromhex("040400010002"))
    assert parse_rtu_frame(1, frame) == bytes.fromhex("040400010002")
    with pytest.raises(ModbusError):
        parse_rtu_frame(1, frame[:-1] + b"\x00")


def test_solarman_request_layout():
    rtu = build_rtu_frame(1, build_read_pdu(4, 0, 54))
    frame = solarman.build_request(2712345678, 0x42, rtu)
    assert frame[0] == 0xA5 and frame[-1] == 0x15
    assert struct.unpack("<H", frame[1:3])[0] == 15 + len(rtu)
    assert frame[3:5] == bytes([0x10, 0x45])
    assert struct.unpack("<I", frame[7:11])[0] == 2712345678
    assert frame[11] == 0x02
    assert frame[26:-2] == rtu
    assert solarman.frame_length(frame[:3]) == len(frame)
    solarman.validate(frame)


def _response(seq: int, rtu: bytes, serial: int = 1) -> bytes:
    payload = bytes([2, 1]) + b"\x00" * 12 + rtu
    out = struct.pack("<BHBBHI", 0xA5, len(payload), 0x10, 0x15, seq, serial) + payload
    return out + bytes([solarman.checksum(out[1:]), 0x15])


def test_solarman_extract_and_double_crc():
    rtu = build_rtu_frame(1, bytes.fromhex("040400010002"))
    assert solarman.extract_rtu(_response(7, rtu), 7) == rtu
    assert solarman.extract_rtu(_response(7, rtu + b"\x00\x00"), 7) == rtu
    with pytest.raises(solarman.SolarmanFrameError):
        solarman.extract_rtu(_response(8, rtu), 7)


def test_solarman_ack():
    hb = _response(0x0105, b"")
    hb = hb[:4] + bytes([solarman.CONTROL_HEARTBEAT]) + hb[5:-2]
    hb = hb + bytes([solarman.checksum(hb[1:]), 0x15])
    ack = solarman.build_ack(hb)
    solarman.validate(ack)
    assert ack[4] == solarman.CONTROL_HEARTBEAT - 0x30
