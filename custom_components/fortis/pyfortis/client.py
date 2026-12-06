"""High level client: identify the inverter, poll a profile, write settings."""

from __future__ import annotations

import logging
import time
from dataclasses import dataclass, field
from typing import Any

from .modbus import (
    ModbusError,
    ModbusExceptionResponse,
    build_read_pdu,
    build_write_pdu,
    parse_response_pdu,
)
from .profile import Block, Item, Profile
from .transport import Transport

_LOGGER = logging.getLogger(__name__)


@dataclass
class Identity:
    serial: str | None = None
    model_name: str | None = None
    inverter_type: int | None = None
    rated_power: int | None = None
    protocol_version: str | None = None
    firmware: dict[str, str] = field(default_factory=dict)
    raw: dict[str, Any] = field(default_factory=dict)

    @property
    def kind(self) -> str:
        t = self.inverter_type
        if t is None:
            return "unknown"
        if t < 100:
            return "single-phase grid-tie"
        if t < 200:
            return "three-phase grid-tie"
        if t < 300:
            return "single-phase hybrid"
        if t < 400:
            return "three-phase hybrid"
        return "unknown"


def _version(value: Any) -> str | None:
    """Afore stores versions as XXX.XX in a U16 (e.g. 10203 -> 102.03)."""
    if not isinstance(value, int) or value in (0, 0xFFFF):
        return None
    return f"{value // 100}.{value % 100:02d}"


class FortisClient:
    """Reads and writes registers described by a :class:`Profile`."""

    def __init__(self, transport: Transport, profile: Profile, controls: bool = True) -> None:
        """`controls=False` skips every writable item (read-only monitoring)."""
        self.transport = transport
        self.profile = profile
        self.controls = controls
        self.identity: Identity | None = None
        self.data: dict[str, Any] = {}
        self._last_read: dict[int, float] = {}
        self.items = [i for i in profile.items if controls or not i.writable]
        self._blocks = profile.plan([i for i in self.items if i.platform != "button"])
        self._unsupported: set[str] = set()

    async def close(self) -> None:
        await self.transport.close()

    async def read_registers(self, code: int, address: int, count: int) -> list[int]:
        request = build_read_pdu(code, address, count)
        return parse_response_pdu(request, await self.transport.execute(request))

    async def write_registers(self, address: int, values: list[int], code: int | None = None) -> None:
        request = build_write_pdu(address, values, code)
        parse_response_pdu(request, await self.transport.execute(request))

    async def _read_items(self, code: int, items: list[Item]) -> dict[str, Any]:
        """Read the span covering `items` and decode each of them."""
        start = min(i.address for i in items)
        end = max(i.end for i in items)
        regs = await self.read_registers(code, start, end - start)
        return {i.key: i.decode(regs[i.address - start : i.end - start]) for i in items}

    async def _read_block(self, block: Block) -> dict[str, Any]:
        try:
            return await self._read_items(block.code, block.items)
        except ModbusExceptionResponse as err:
            if len(block.items) == 1:
                raise
            # Some firmwares reject reads touching unimplemented registers: fall back to one read per item
            _LOGGER.debug("Block %s@%s rejected (%s), reading items one by one", block.address, block.count, err)
            values: dict[str, Any] = {}
            for item in block.items:
                if item.key in self._unsupported:
                    continue
                try:
                    values.update(await self._read_items(block.code, [item]))
                except ModbusExceptionResponse:
                    _LOGGER.info("Register %s (%s) not supported by this inverter", item.address, item.key)
                    self._unsupported.add(item.key)
            return values

    async def identify(self) -> Identity:
        """Read model, type, rated power, serial and firmware versions."""
        identity_items = list(self.profile.identity.values())
        values: dict[str, Any] = {}
        if identity_items:
            for code in sorted({i.code for i in identity_items}):
                values.update(await self._read_items(code, [i for i in identity_items if i.code == code]))
        ident = Identity(
            serial=values.get("serial_number"),
            model_name=values.get("inverter_name"),
            inverter_type=values.get("inverter_type"),
            rated_power=values.get("rated_power"),
            protocol_version=_version(values.get("protocol_version")),
            raw=values,
        )
        for key in ("master_version", "slave_version", "hmi_version", "hardware_version"):
            if (v := _version(values.get(key))) is not None:
                ident.firmware[key.removesuffix("_version")] = v
        lo_hi = self.profile.inverter_types
        if lo_hi and ident.inverter_type is not None and not lo_hi[0] <= ident.inverter_type <= lo_hi[1]:
            _LOGGER.warning(
                "Inverter type %s (%s) is outside the range %s-%s expected by profile %s",
                ident.inverter_type,
                ident.kind,
                lo_hi[0],
                lo_hi[1],
                self.profile.name,
            )
        self.identity = ident
        return ident

    async def poll(self, force: bool = False) -> dict[str, Any]:
        """Read every block whose interval has elapsed and return all known values."""
        now = time.monotonic()
        errors: list[Exception] = []
        succeeded = 0
        for index, block in enumerate(self._blocks):
            last = self._last_read.get(index)
            if not force and last is not None and now - last < block.interval - 1:
                continue
            try:
                self.data.update(await self._read_block(block))
                self._last_read[index] = now
                succeeded += 1
            except (OSError, TimeoutError, ModbusError) as err:
                _LOGGER.debug("Reading block %s@%s failed: %r", block.address, block.count, err)
                errors.append(err)
        if errors and not succeeded:
            raise errors[0]
        return dict(self.data)

    async def write(self, key: str, value: Any) -> Any:
        """Write a writable item and return the value read back."""
        item = self.profile.by_key[key]
        if not item.writable or not self.controls:
            raise ValueError(f"{key} is read-only")
        if item.platform == "number":
            limit = item.max
            if isinstance(limit, str) and self.identity and limit == "rated_power":
                limit = self.identity.rated_power
            if (
                item.min is not None
                and float(value) < float(item.min)
                or isinstance(limit, (int, float))
                and float(value) > float(limit)
            ):
                raise ValueError(f"{key}: {value} outside [{item.min}, {limit}]")
        current = None
        if item.bit is not None:
            current = await self.read_registers(item.code, item.address, item.count)
        regs = item.encode(value, current)
        await self.write_registers(item.address, regs, item.write_code)
        if item.platform == "button":
            return None
        readback = await self._read_items(item.code, [item])
        self.data.update(readback)
        return readback[key]
