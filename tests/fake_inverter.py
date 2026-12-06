"""In-memory Afore inverter speaking Solarman V5, Modbus TCP or RTU over TCP."""

from __future__ import annotations

import asyncio
import struct

from pyfortis import solarman
from pyfortis.modbus import crc16, parse_tcp_header


class FakeInverter:
    def __init__(self, logger_serial: int = 2712345678, slave: int = 1) -> None:
        self.logger_serial = logger_serial
        self.slave = slave
        self.input: dict[int, int] = {}
        self.holding: dict[int, int] = {}
        self.writes: list[tuple[int, list[int]]] = []
        self.reject: set[int] = set()  # addresses answering "illegal data address"
        self.send_heartbeat_first = False

    def set_u32(self, table: dict[int, int], address: int, value: int) -> None:
        value &= 0xFFFFFFFF
        table[address], table[address + 1] = value >> 16, value & 0xFFFF

    def set_ascii(self, table: dict[int, int], address: int, text: str, count: int) -> None:
        raw = text.encode().ljust(count * 2, b"\x00")
        for i in range(count):
            table[address + i] = raw[2 * i] << 8 | raw[2 * i + 1]

    def handle_pdu(self, pdu: bytes) -> bytes:
        function = pdu[0]
        if function in (3, 4):
            address, count = struct.unpack(">HH", pdu[1:5])
            if any(a in self.reject for a in range(address, address + count)):
                return bytes([function | 0x80, 0x02])
            table = self.holding if function == 3 else self.input
            values = [table.get(a, 0) for a in range(address, address + count)]
            return bytes([function, count * 2]) + b"".join(struct.pack(">H", v) for v in values)
        if function == 6:
            address, value = struct.unpack(">HH", pdu[1:5])
            self.holding[address] = value
            self.writes.append((address, [value]))
            return pdu[:5]
        if function == 16:
            address, count = struct.unpack(">HH", pdu[1:5])
            values = list(struct.unpack(f">{count}H", pdu[6 : 6 + 2 * count]))
            for i, v in enumerate(values):
                self.holding[address + i] = v
            self.writes.append((address, values))
            return pdu[:5]
        return bytes([function | 0x80, 0x01])

    def handle_rtu(self, frame: bytes) -> bytes:
        assert crc16(frame[:-2]) == frame[-2:], "bad request CRC"
        adu = bytes([frame[0]]) + self.handle_pdu(frame[1:-2])
        return adu + crc16(adu)

    # ------------------------------------------------------------ servers
    async def _solarman(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        try:
            while True:
                head = await reader.readexactly(3)
                frame = head + await reader.readexactly(solarman.frame_length(head) - 3)
                solarman.validate(frame)
                if solarman.control_code(frame) != solarman.CONTROL_REQUEST:
                    continue  # ack of our heartbeat
                if solarman.frame_serial(frame) != self.logger_serial:
                    continue  # real loggers silently ignore wrong serials
                if self.send_heartbeat_first:
                    hb_payload = b"\x00"
                    hb = (
                        struct.pack(
                            "<BHBBHI",
                            0xA5,
                            len(hb_payload),
                            0x10,
                            solarman.CONTROL_HEARTBEAT,
                            0x0101,
                            self.logger_serial,
                        )
                        + hb_payload
                    )
                    writer.write(hb + bytes([solarman.checksum(hb[1:]), 0x15]))
                rtu = frame[11 + 15 : -2]
                reply_rtu = self.handle_rtu(rtu)
                payload = bytes([0x02, 0x01]) + b"\x00" * 12 + reply_rtu
                seq = struct.unpack("<H", frame[5:7])[0]
                out = struct.pack("<BHBBHI", 0xA5, len(payload), 0x10, 0x15, seq, self.logger_serial) + payload
                writer.write(out + bytes([solarman.checksum(out[1:]), 0x15]))
                await writer.drain()
        except asyncio.IncompleteReadError:
            pass
        finally:
            writer.close()

    async def _modbus_tcp(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        try:
            while True:
                transaction, length, unit = parse_tcp_header(await reader.readexactly(7))
                pdu = await reader.readexactly(length - 1)
                reply = self.handle_pdu(pdu)
                writer.write(struct.pack(">HHHB", transaction, 0, len(reply) + 1, unit) + reply)
                await writer.drain()
        except asyncio.IncompleteReadError:
            pass
        finally:
            writer.close()

    async def _rtu_over_tcp(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        try:
            while True:
                head = await reader.readexactly(2)
                rest = await reader.readexactly(4)
                frame = head + rest
                if head[1] == 16:
                    count_bytes = await reader.readexactly(1)
                    frame += count_bytes + await reader.readexactly(count_bytes[0])
                frame += await reader.readexactly(2)
                reply = self.handle_rtu(frame)
                # deliver in two chunks to exercise stream reassembly
                writer.write(reply[:3])
                await writer.drain()
                await asyncio.sleep(0.01)
                writer.write(reply[3:])
                await writer.drain()
        except asyncio.IncompleteReadError:
            pass
        finally:
            writer.close()

    async def serve(self, kind: str) -> asyncio.base_events.Server:
        handler = {"solarman": self._solarman, "modbus_tcp": self._modbus_tcp, "rtu_over_tcp": self._rtu_over_tcp}[kind]
        return await asyncio.start_server(handler, "127.0.0.1", 0)


def afore_6k() -> FakeInverter:
    """A plausible Fortis FRT-6M-SLP / Afore AF6K-SLP register image."""
    inv = FakeInverter()
    i = inv.input
    inv.set_ascii(i, 0, "AF6K-SLP", 6)
    i[6] = 201
    inv.set_u32(i, 7, 6000)
    i[20] = 104
    i[25] = 10203
    inv.set_ascii(i, 41, "A62SLP1234567890", 8)
    i[49] = 18
    i[507] = 2315  # 231.5 V
    i[510] = (-512) & 0xFFFF  # -5.12 A
    i[513] = 5001
    inv.set_u32(i, 522, 1180)
    inv.set_u32(i, 535, -350)  # importing 350 W
    inv.set_u32(i, 547, 1530)
    inv.set_u32(i, 553, 2450)
    i[555], i[556], i[557] = 3820, 412, 1574
    i[558], i[559], i[560] = 3605, 243, 876
    i[1006], i[1007] = 0, 123  # 12.3 kWh
    inv.set_u32(i, 1026, 45678)
    i[2000] = 4
    i[2001] = 251
    i[2002] = 67
    i[2004] = 523
    i[2005] = (-2350) & 0xFFFF
    inv.set_u32(i, 2007, -1229)
    i[2500] = 3
    i[2514] = (-15) & 0xFFFF
    inv.set_u32(i, 3008, 1 << 0)  # C01 GridLossFault
    inv.set_u32(i, 3026, 0)
    h = inv.holding
    h[2500] = 0
    h[2501] = 0xBB
    inv.set_u32(h, 2502, 0)
    h[2504] = 500
    h[2509] = 2 << 8 | 30  # 02:30
    inv.set_u32(h, 206, 1 << 0 | 1 << 3)
    h[3000] = 1
    return inv
