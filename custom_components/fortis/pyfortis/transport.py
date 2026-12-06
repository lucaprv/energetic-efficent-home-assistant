"""Transports: Solarman V5, Modbus TCP, Modbus RTU over TCP and Modbus RTU over serial (RS485)."""

from __future__ import annotations

import asyncio
import logging
import random
from abc import ABC, abstractmethod
from typing import Any

from . import solarman
from .modbus import (
    ModbusError,
    ModbusExceptionResponse,
    build_rtu_frame,
    build_tcp_frame,
    expected_response_length,
    parse_rtu_frame,
    parse_tcp_header,
)

_LOGGER = logging.getLogger(__name__)

TRANSPORT_SOLARMAN = "solarman"
TRANSPORT_MODBUS_TCP = "modbus_tcp"
TRANSPORT_RTU_OVER_TCP = "rtu_over_tcp"
TRANSPORT_SERIAL = "serial"
TRANSPORTS = (TRANSPORT_SOLARMAN, TRANSPORT_MODBUS_TCP, TRANSPORT_RTU_OVER_TCP, TRANSPORT_SERIAL)

DEFAULT_PORTS = {TRANSPORT_SOLARMAN: 8899, TRANSPORT_MODBUS_TCP: 502, TRANSPORT_RTU_OVER_TCP: 8899}


class Transport(ABC):
    """Exchanges one Modbus PDU at a time with the inverter."""

    def __init__(self, slave: int = 1, timeout: float = 5.0, retries: int = 2) -> None:
        self.slave = slave
        self.timeout = timeout
        self.retries = retries
        self._reader: asyncio.StreamReader | None = None
        self._writer: asyncio.StreamWriter | None = None
        self._lock = asyncio.Lock()

    @property
    @abstractmethod
    def name(self) -> str:
        """Human readable endpoint."""

    @abstractmethod
    async def _open(self) -> tuple[asyncio.StreamReader, asyncio.StreamWriter]:
        """Open the underlying stream."""

    @abstractmethod
    async def _exchange(self, pdu: bytes) -> bytes:
        """Send a request PDU, return the response PDU."""

    @property
    def connected(self) -> bool:
        return self._writer is not None and not self._writer.is_closing()

    async def connect(self) -> None:
        if not self.connected:
            self._reader, self._writer = await asyncio.wait_for(self._open(), self.timeout)
            _LOGGER.debug("[%s] connected", self.name)

    async def close(self) -> None:
        writer, self._reader, self._writer = self._writer, None, None
        if writer is not None:
            writer.close()
            try:
                await writer.wait_closed()
            except Exception:  # noqa: BLE001 - closing a broken socket
                pass

    async def execute(self, pdu: bytes) -> bytes:
        """Send a PDU and return the response PDU, reconnecting and retrying on I/O errors."""
        async with self._lock:
            last_error: Exception | None = None
            for attempt in range(self.retries + 1):
                try:
                    await self.connect()
                    _LOGGER.debug("[%s] SENT PDU %s", self.name, pdu.hex(" "))
                    response = await asyncio.wait_for(self._exchange(pdu), self.timeout)
                    _LOGGER.debug("[%s] RECV PDU %s", self.name, response.hex(" "))
                    return response
                except ModbusExceptionResponse:
                    raise  # the device answered: retrying will not help
                except (OSError, asyncio.TimeoutError, asyncio.IncompleteReadError, ModbusError) as err:
                    last_error = err
                    _LOGGER.debug("[%s] attempt %s failed: %r", self.name, attempt + 1, err)
                    await self.close()
                    if attempt < self.retries:
                        await asyncio.sleep(0.5 * (attempt + 1))
            assert last_error is not None
            raise last_error

    async def _write(self, data: bytes) -> None:
        assert self._writer is not None
        self._writer.write(data)
        await self._writer.drain()

    async def _read_rtu_frame(self) -> bytes:
        """Read one Modbus RTU response frame from the stream."""
        assert self._reader is not None
        head = await self._reader.readexactly(3)  # slave, function, byte count / exception code / addr hi
        length = expected_response_length(head[1:3])
        if length is None:
            raise ModbusError(f"Unknown function in response: {head.hex(' ')}")
        rest = await self._reader.readexactly(1 + length + 2 - 3)
        return head + rest


class _TcpMixin:
    host: str
    port: int

    async def _open(self) -> tuple[asyncio.StreamReader, asyncio.StreamWriter]:
        return await asyncio.open_connection(self.host, self.port)

    @property
    def name(self) -> str:
        return f"{self.host}:{self.port}"


class SolarmanV5Transport(_TcpMixin, Transport):
    """Modbus RTU wrapped in Solarman V5 frames (logger serial number required)."""

    def __init__(self, host: str, logger_serial: int, port: int = 8899, **kwargs: Any) -> None:
        super().__init__(**kwargs)
        self.host = host
        self.port = port
        self.logger_serial = logger_serial
        self._sequence = random.randint(1, 0xFE)

    def _next_sequence(self) -> int:
        self._sequence = (self._sequence + 1) & 0xFF or 1
        return self._sequence

    async def _read_frame(self) -> bytes:
        assert self._reader is not None
        head = await self._reader.readexactly(3)
        while head[0] != solarman.START:  # resynchronise on garbage
            head = head[1:] + await self._reader.readexactly(1)
        return head + await self._reader.readexactly(solarman.frame_length(head) - 3)

    async def _exchange(self, pdu: bytes) -> bytes:
        sequence = self._next_sequence()
        await self._write(solarman.build_request(self.logger_serial, sequence, build_rtu_frame(self.slave, pdu)))
        while True:
            frame = await self._read_frame()
            code = solarman.control_code(frame)
            if code in solarman.UNSOLICITED:
                _LOGGER.debug("[%s] logger frame 0x%02X, acknowledging", self.name, code)
                await self._write(solarman.build_ack(frame))
                continue
            if frame[5] != sequence:
                _LOGGER.debug("[%s] stale frame (seq %s != %s) dropped", self.name, frame[5], sequence)
                continue
            if solarman.frame_serial(frame) != self.logger_serial:
                raise solarman.SolarmanFrameError(
                    f"Logger answered with serial {solarman.frame_serial(frame)}, configured {self.logger_serial}"
                )
            return parse_rtu_frame(self.slave, solarman.extract_rtu(frame, sequence))


class ModbusTcpTransport(_TcpMixin, Transport):
    """Standard Modbus TCP (MBAP header), e.g. RS485-to-Ethernet gateways in Modbus TCP mode."""

    def __init__(self, host: str, port: int = 502, **kwargs: Any) -> None:
        super().__init__(**kwargs)
        self.host = host
        self.port = port
        self._transaction = random.randint(0, 0xFFFF)

    async def _exchange(self, pdu: bytes) -> bytes:
        assert self._reader is not None
        self._transaction = (self._transaction + 1) & 0xFFFF
        await self._write(build_tcp_frame(self._transaction, self.slave, pdu))
        while True:
            transaction, length, _unit = parse_tcp_header(await self._reader.readexactly(7))
            body = await self._reader.readexactly(length - 1)
            if transaction == self._transaction:
                return body
            _LOGGER.debug("[%s] stale transaction %s dropped", self.name, transaction)


class RtuOverTcpTransport(_TcpMixin, Transport):
    """Raw Modbus RTU frames over a TCP socket (transparent RS485-to-Ethernet/Wi-Fi adapters)."""

    def __init__(self, host: str, port: int = 8899, **kwargs: Any) -> None:
        super().__init__(**kwargs)
        self.host = host
        self.port = port

    async def _exchange(self, pdu: bytes) -> bytes:
        assert self._reader is not None
        while self._reader._buffer:  # type: ignore[attr-defined]  # drop late bytes of a previous answer
            self._reader._buffer.clear()  # type: ignore[attr-defined]
        await self._write(build_rtu_frame(self.slave, pdu))
        return parse_rtu_frame(self.slave, await self._read_rtu_frame())


class SerialRtuTransport(Transport):
    """Modbus RTU over a local serial port (USB-RS485 adapter wired to the inverter COM/RS485 port)."""

    def __init__(
        self,
        device: str,
        baudrate: int = 9600,
        bytesize: int = 8,
        parity: str = "N",
        stopbits: int = 1,
        **kwargs: Any,
    ) -> None:
        super().__init__(**kwargs)
        self.device = device
        self.baudrate = baudrate
        self.bytesize = bytesize
        self.parity = parity
        self.stopbits = stopbits

    @property
    def name(self) -> str:
        return f"{self.device}@{self.baudrate}"

    async def _open(self) -> tuple[asyncio.StreamReader, asyncio.StreamWriter]:
        try:
            from serial_asyncio_fast import open_serial_connection
        except ImportError:  # pragma: no cover - fallback for standalone use
            from serial_asyncio import open_serial_connection  # type: ignore[no-redef]
        return await open_serial_connection(
            url=self.device,
            baudrate=self.baudrate,
            bytesize=self.bytesize,
            parity=self.parity,
            stopbits=self.stopbits,
        )

    async def _exchange(self, pdu: bytes) -> bytes:
        assert self._reader is not None
        self._reader._buffer.clear()  # type: ignore[attr-defined]
        # Modbus RTU requires >= 3.5 character times of silence between frames
        await asyncio.sleep(max(0.005, 38.5 / self.baudrate))
        await self._write(build_rtu_frame(self.slave, pdu))
        return parse_rtu_frame(self.slave, await self._read_rtu_frame())


def create_transport(kind: str, **options: Any) -> Transport:
    """Factory used by the client / Home Assistant config entries."""
    common = {k: options[k] for k in ("slave", "timeout", "retries") if k in options and options[k] is not None}
    if kind == TRANSPORT_SOLARMAN:
        return SolarmanV5Transport(
            options["host"], int(options["logger_serial"]), int(options.get("port") or 8899), **common
        )
    if kind == TRANSPORT_MODBUS_TCP:
        return ModbusTcpTransport(options["host"], int(options.get("port") or 502), **common)
    if kind == TRANSPORT_RTU_OVER_TCP:
        return RtuOverTcpTransport(options["host"], int(options.get("port") or 8899), **common)
    if kind == TRANSPORT_SERIAL:
        return SerialRtuTransport(
            options["device"],
            baudrate=int(options.get("baudrate") or 9600),
            bytesize=int(options.get("bytesize") or 8),
            parity=options.get("parity") or "N",
            stopbits=int(options.get("stopbits") or 1),
            **common,
        )
    raise ValueError(f"Unknown transport {kind!r}")
