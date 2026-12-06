"""Diagnostics download (Settings > Devices > Fortis > Download diagnostics)."""

from __future__ import annotations

from dataclasses import asdict
from typing import Any

from homeassistant.components.diagnostics import async_redact_data
from homeassistant.const import CONF_HOST
from homeassistant.core import HomeAssistant

from .const import CONF_LOGGER_SERIAL
from .coordinator import FortisConfigEntry

TO_REDACT = {CONF_HOST, CONF_LOGGER_SERIAL, "serial", "serial_number"}


async def async_get_config_entry_diagnostics(hass: HomeAssistant, entry: FortisConfigEntry) -> dict[str, Any]:
    coordinator = entry.runtime_data
    identity = asdict(coordinator.identity) if coordinator.identity else {}
    identity["raw"] = {k: str(v) for k, v in identity.get("raw", {}).items()}
    return {
        "entry": async_redact_data({"data": dict(entry.data), "options": dict(entry.options)}, TO_REDACT),
        "identity": async_redact_data(identity, TO_REDACT),
        "profile": coordinator.client.profile.name,
        "data": {
            k: v if isinstance(v, (int, float, bool, list, type(None))) else str(v)
            for k, v in (coordinator.data or {}).items()
        },
    }
