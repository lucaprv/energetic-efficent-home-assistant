"""YAML register profiles: item definitions, decoding/encoding and read planning.

The idea of describing an inverter with a YAML file of grouped register items
comes from ha-solarman's inverter_definitions (MIT, (c) 2024 David Rapan and
Contributors). The schema here is a simplified, self-contained variant; see
profiles/README.md for the reference.
"""

from __future__ import annotations

import datetime as dt
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import yaml

from .faults import FAULTS
from .modbus import MAX_READ_COUNT, READ_HOLDING, READ_INPUT, WRITE_MULTIPLE, WRITE_SINGLE

TYPE_SIZES = {"u16": 1, "s16": 1, "u32": 2, "s32": 2, "hm": 1}
TYPES = (*TYPE_SIZES, "ascii", "faults")
PLATFORMS = ("sensor", "binary_sensor", "select", "number", "switch", "time", "button")
WRITABLE = ("select", "number", "switch", "time", "button")


class ProfileError(ValueError):
    """Invalid profile definition."""


@dataclass(slots=True)
class Item:
    key: str
    name: str
    address: int
    type: str = "u16"
    code: int = READ_INPUT
    count: int = 1
    scale: float = 1.0
    precision: int | None = None
    unit: str | None = None
    device_class: str | None = None
    state_class: str | None = None
    entity_category: str | None = None
    icon: str | None = None
    platform: str = "sensor"
    enabled: bool = True
    interval: int = 10
    lookup: dict[int, str] = field(default_factory=dict)
    bit: int | None = None
    on: int | None = None
    off: int | None = None
    press: int | None = None
    min: float | None = None
    max: float | str | None = None
    step: float | None = None
    write_code: int | None = None
    description: str | None = None

    @property
    def writable(self) -> bool:
        return self.platform in WRITABLE

    @property
    def end(self) -> int:
        return self.address + self.count

    @property
    def signed(self) -> bool:
        return self.type in ("s16", "s32")

    def decode(self, regs: list[int]) -> Any:
        """Turn the item's raw registers into a value."""
        t = self.type
        if t == "ascii":
            raw = b"".join(r.to_bytes(2, "big") for r in regs)
            return raw.replace(b"\x00", b"").decode("ascii", "replace").strip() or None
        if t == "faults":
            return decode_faults(self.address, regs)
        raw = _combine(regs)
        if t == "hm":
            hour, minute = raw >> 8, raw & 0xFF
            return dt.time(hour, minute) if hour < 24 and minute < 60 else None
        if self.bit is not None:
            return bool(raw >> self.bit & 1)
        if self.signed:
            bits = 16 * len(regs)
            if raw >= 1 << (bits - 1):
                raw -= 1 << bits
        if self.platform == "switch" and self.on is not None:
            return raw == self.on
        if self.lookup:
            return self.lookup.get(raw, f"Unknown ({raw})")
        if self.scale != 1:
            value = raw * self.scale
            return round(value, self.precision if self.precision is not None else _digits(self.scale))
        return raw

    def encode(self, value: Any, current: list[int] | None = None) -> list[int]:
        """Turn a value into raw registers to write. `current` is needed for bit items."""
        if self.type == "hm":
            if isinstance(value, str):
                value = dt.time.fromisoformat(value)
            raw = value.hour << 8 | value.minute
        elif self.platform == "button":
            raw = self.press if self.press is not None else 1
        elif self.bit is not None:
            if current is None:
                raise ValueError(f"{self.key}: current value required to change a single bit")
            raw = _combine(current)
            raw = raw | (1 << self.bit) if value else raw & ~(1 << self.bit)
        elif self.platform == "switch" and self.on is not None:
            raw = self.on if value else self.off
        elif self.lookup:
            if isinstance(value, str):
                matches = [k for k, v in self.lookup.items() if v == value]
                if not matches:
                    raise ValueError(f"{self.key}: invalid option {value!r}")
                raw = matches[0]
            else:
                raw = int(value)
        else:
            raw = round(float(value) / self.scale)
        bits = 16 * self.count
        if raw < 0:
            if not self.signed:
                raise ValueError(f"{self.key}: negative value for unsigned register")
            raw += 1 << bits
        if not 0 <= raw < 1 << bits:
            raise ValueError(f"{self.key}: value {value!r} out of range")
        return [raw >> 16 & 0xFFFF, raw & 0xFFFF] if self.count == 2 else [raw]

    @property
    def options(self) -> list[str]:
        return list(dict.fromkeys(self.lookup.values()))


def _combine(regs: list[int]) -> int:
    raw = 0
    for r in regs:  # Afore: high word first
        raw = raw << 16 | r
    return raw


def _digits(scale: float) -> int:
    text = f"{scale:.6f}".rstrip("0")
    return len(text.split(".")[1]) if "." in text else 0


def decode_faults(base: int, regs: list[int]) -> list[str]:
    active: list[str] = []
    for i in range(0, len(regs) - 1, 2):
        register = base + i
        word = regs[i] << 16 | regs[i + 1]
        names = FAULTS.get(register, {})
        for bit in range(32):
            if word >> bit & 1:
                code, name = names.get(bit, (f"R{register}.{bit}", "Unknown"))
                active.append(f"{code} {name}")
    return active


@dataclass(slots=True)
class Block:
    code: int
    address: int
    count: int
    interval: int
    items: list[Item]


@dataclass
class Profile:
    name: str
    manufacturer: str
    model: str
    inverter_types: tuple[int, int] | None
    items: list[Item]
    identity: dict[str, Item]
    max_gap: int = 16
    max_size: int = 100

    @property
    def by_key(self) -> dict[str, Item]:
        return {i.key: i for i in self.items}

    def plan(self, items: list[Item] | None = None) -> list[Block]:
        """Group items into as few contiguous reads as possible."""
        items = self.items if items is None else items
        blocks: list[Block] = []
        groups: dict[tuple[int, int], list[Item]] = {}
        for item in items:
            groups.setdefault((item.code, item.interval), []).append(item)
        for (code, interval), group in sorted(groups.items()):
            current: Block | None = None
            for item in sorted(group, key=lambda i: i.address):
                if (
                    current is not None
                    and item.address - (current.address + current.count) <= self.max_gap
                    and max(item.end, current.address + current.count) - current.address <= self.max_size
                ):
                    current.count = max(current.count, item.end - current.address)
                    current.items.append(item)
                    continue
                current = Block(code, item.address, item.count, interval, [item])
                blocks.append(current)
        return blocks


def _int(value: Any) -> int:
    return int(value, 0) if isinstance(value, str) else int(value)


def _parse_item(raw: dict[str, Any], group: dict[str, Any], defaults: dict[str, Any]) -> Item:
    merged = {**defaults, **{k: v for k, v in group.items() if k != "items"}, **raw}
    for required in ("key", "name", "address"):
        if required not in merged:
            raise ProfileError(f"Item {raw!r} is missing {required!r}")
    kind = merged.get("type", "u16")
    if kind not in TYPES:
        raise ProfileError(f"{merged['key']}: unknown type {kind!r}")
    count = _int(merged["count"]) if "count" in merged else TYPE_SIZES.get(kind)
    if count is None:
        raise ProfileError(f"{merged['key']}: type {kind} needs 'count'")
    platform = merged.get("platform", "sensor")
    if platform not in PLATFORMS:
        raise ProfileError(f"{merged['key']}: unknown platform {platform!r}")
    code = _int(merged.get("code", READ_INPUT))
    if platform in WRITABLE:
        code = READ_HOLDING
    write_code = merged.get("write_code")
    if platform in WRITABLE and write_code is None:
        write_code = WRITE_SINGLE if count == 1 else WRITE_MULTIPLE
    lookup = {_int(k): str(v) for k, v in (merged.get("lookup") or {}).items()}
    return Item(
        key=merged["key"],
        name=merged["name"],
        address=_int(merged["address"]),
        type=kind,
        code=code,
        count=count,
        scale=float(merged.get("scale", 1)),
        precision=merged.get("precision"),
        unit=merged.get("unit"),
        device_class=merged.get("device_class"),
        state_class=merged.get("state_class"),
        entity_category=merged.get("entity_category"),
        icon=merged.get("icon"),
        platform=platform,
        enabled=bool(merged.get("enabled", True)),
        interval=int(merged.get("interval", 10)),
        lookup=lookup,
        bit=merged.get("bit"),
        on=_int(merged["value_on"]) if "value_on" in merged else None,
        off=_int(merged["value_off"]) if "value_off" in merged else None,
        press=_int(merged["press"]) if "press" in merged else None,
        min=merged.get("min"),
        max=merged.get("max"),
        step=merged.get("step"),
        write_code=_int(write_code) if write_code is not None else None,
        description=merged.get("description"),
    )


def parse_profile(data: dict[str, Any], name: str = "profile") -> Profile:
    info = data.get("info", {})
    defaults = data.get("defaults", {})
    items: list[Item] = []
    for group in data.get("groups", []):
        for raw in group.get("items", []):
            items.append(_parse_item(raw, group, defaults))
    keys = [i.key for i in items]
    if duplicates := {k for k in keys if keys.count(k) > 1}:
        raise ProfileError(f"Duplicate keys: {sorted(duplicates)}")
    identity = {raw["key"]: _parse_item(raw, {}, {"interval": 0}) for raw in data.get("identity", [])}
    types = info.get("inverter_types")
    for item in items:
        if item.count > MAX_READ_COUNT:
            raise ProfileError(f"{item.key}: too many registers")
        if item.platform == "switch" and item.bit is None and item.on is None:
            raise ProfileError(f"{item.key}: switch needs 'bit' or 'value_on'/'value_off'")
        if item.platform == "select" and not item.lookup:
            raise ProfileError(f"{item.key}: select needs 'lookup'")
    return Profile(
        name=name,
        manufacturer=info.get("manufacturer", "Unknown"),
        model=info.get("model", name),
        inverter_types=(int(types[0]), int(types[1])) if types else None,
        items=items,
        identity=identity,
        max_gap=int(info.get("max_gap", 16)),
        max_size=int(info.get("max_size", 100)),
    )


PROFILES_DIR = Path(__file__).resolve().parent.parent / "profiles"


def available_profiles(directory: Path = PROFILES_DIR) -> list[str]:
    return sorted(p.name for p in directory.glob("*.yaml"))


def load_profile(name_or_path: str | Path, directory: Path = PROFILES_DIR) -> Profile:
    path = Path(name_or_path)
    if not path.is_file():
        path = directory / str(name_or_path)
    with path.open(encoding="utf-8") as fh:
        return parse_profile(yaml.safe_load(fh), path.name)
