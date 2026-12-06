"""Polling coordinator wrapping the pyfortis client."""

from __future__ import annotations

import logging
from datetime import timedelta
from typing import Any

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import CONF_HOST, CONF_PORT
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import ConfigEntryNotReady, HomeAssistantError
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.update_coordinator import DataUpdateCoordinator, UpdateFailed

from .const import (
    CONF_BAUDRATE,
    CONF_CONTROLS,
    CONF_DEVICE,
    CONF_LOGGER_SERIAL,
    CONF_PARITY,
    CONF_PROFILE,
    CONF_SCAN_INTERVAL,
    CONF_SLAVE,
    CONF_STOPBITS,
    CONF_TRANSPORT,
    DEFAULT_PROFILE,
    DEFAULT_SCAN_INTERVAL,
    DEFAULT_TIMEOUT,
    DOMAIN,
)
from .pyfortis import FortisClient, Identity, ModbusError, Profile, create_transport, load_profile

_LOGGER = logging.getLogger(__name__)

type FortisConfigEntry = ConfigEntry[FortisCoordinator]


def build_client(data: dict[str, Any], profile: Profile, controls: bool) -> FortisClient:
    transport = create_transport(
        data[CONF_TRANSPORT],
        host=data.get(CONF_HOST),
        port=data.get(CONF_PORT),
        logger_serial=data.get(CONF_LOGGER_SERIAL),
        device=data.get(CONF_DEVICE),
        baudrate=data.get(CONF_BAUDRATE),
        parity=data.get(CONF_PARITY),
        stopbits=data.get(CONF_STOPBITS),
        slave=data.get(CONF_SLAVE, 1),
        timeout=DEFAULT_TIMEOUT,
    )
    return FortisClient(transport, profile, controls=controls)


class FortisCoordinator(DataUpdateCoordinator[dict[str, Any]]):
    """Polls the inverter; every block keeps its own interval inside the client."""

    config_entry: FortisConfigEntry

    def __init__(self, hass: HomeAssistant, entry: FortisConfigEntry) -> None:
        super().__init__(
            hass,
            _LOGGER,
            config_entry=entry,
            name=f"{DOMAIN} {entry.title}",
            update_interval=timedelta(seconds=entry.options.get(CONF_SCAN_INTERVAL, DEFAULT_SCAN_INTERVAL)),
        )
        self.client: FortisClient
        self.identity: Identity | None = None

    @property
    def controls(self) -> bool:
        return bool(self.config_entry.options.get(CONF_CONTROLS, self.config_entry.data.get(CONF_CONTROLS, False)))

    async def async_setup(self) -> None:
        name = self.config_entry.data.get(CONF_PROFILE, DEFAULT_PROFILE)
        profile = await self.hass.async_add_executor_job(load_profile, name)
        self.client = build_client(dict(self.config_entry.data), profile, self.controls)
        try:
            self.identity = await self.client.identify()
        except (OSError, TimeoutError, ModbusError) as err:
            await self.client.close()
            raise ConfigEntryNotReady(f"Inverter not reachable: {err}") from err

    async def _async_update_data(self) -> dict[str, Any]:
        try:
            return await self.client.poll()
        except (OSError, TimeoutError, ModbusError) as err:
            raise UpdateFailed(f"Error communicating with inverter: {err}") from err

    async def async_write(self, key: str, value: Any) -> None:
        try:
            await self.client.write(key, value)
        except (OSError, TimeoutError, ModbusError, ValueError) as err:
            raise HomeAssistantError(f"Writing {key} failed: {err}") from err
        self.async_set_updated_data(dict(self.client.data))

    @property
    def device_info(self) -> DeviceInfo:
        ident = self.identity or Identity()
        profile = self.client.profile
        return DeviceInfo(
            identifiers={(DOMAIN, ident.serial or self.config_entry.entry_id)},
            manufacturer=profile.manufacturer,
            model=ident.model_name or profile.model,
            model_id=str(ident.inverter_type) if ident.inverter_type is not None else None,
            name=self.config_entry.title,
            serial_number=ident.serial,
            sw_version=ident.firmware.get("master"),
            hw_version=ident.firmware.get("hardware"),
        )
