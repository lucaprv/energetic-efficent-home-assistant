"""Config flow: pick the connection (Solarman logger, RS485 serial, RS485-over-TCP, Modbus TCP)."""

from __future__ import annotations

import logging
from typing import Any

import voluptuous as vol
from homeassistant.config_entries import ConfigFlow, ConfigFlowResult, OptionsFlow
from homeassistant.const import CONF_HOST, CONF_PORT
from homeassistant.core import callback
from homeassistant.helpers import selector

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
    DEFAULT_BAUDRATE,
    DEFAULT_PROFILE,
    DEFAULT_SCAN_INTERVAL,
    DEFAULT_SLAVE,
    DOMAIN,
)
from .coordinator import build_client
from .pyfortis import (
    DEFAULT_PORTS,
    TRANSPORT_MODBUS_TCP,
    TRANSPORT_RTU_OVER_TCP,
    TRANSPORT_SERIAL,
    TRANSPORT_SOLARMAN,
    ModbusError,
    available_profiles,
    load_profile,
)
from .pyfortis.discovery import discover

_LOGGER = logging.getLogger(__name__)

BAUDRATES = ["2400", "4800", "9600", "19200", "38400", "57600", "115200"]


def _common_fields(profiles: list[str], defaults: dict[str, Any]) -> dict[Any, Any]:
    return {
        vol.Required(CONF_SLAVE, default=defaults.get(CONF_SLAVE, DEFAULT_SLAVE)): vol.All(
            vol.Coerce(int), vol.Range(1, 247)
        ),
        vol.Required(CONF_PROFILE, default=defaults.get(CONF_PROFILE, DEFAULT_PROFILE)): selector.SelectSelector(
            selector.SelectSelectorConfig(options=profiles, mode=selector.SelectSelectorMode.DROPDOWN)
        ),
        vol.Required(CONF_CONTROLS, default=defaults.get(CONF_CONTROLS, False)): bool,
    }


def _list_serial_ports() -> list[str]:
    try:
        from serial.tools import list_ports
    except ImportError:
        return []
    ports = []
    for port in list_ports.comports():
        by_id = getattr(port, "device_path", None)
        ports.append(by_id or port.device)
    return sorted(set(ports))


class FortisConfigFlow(ConfigFlow, domain=DOMAIN):
    VERSION = 1

    def __init__(self) -> None:
        self._profiles: list[str] = []
        self._solarman: dict[str, Any] = {}
        self._discovered_serial: int | None = None

    @staticmethod
    @callback
    def async_get_options_flow(config_entry) -> OptionsFlow:
        return FortisOptionsFlow()

    async def _profiles_list(self) -> list[str]:
        if not self._profiles:
            self._profiles = await self.hass.async_add_executor_job(available_profiles)
        return self._profiles

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        return self.async_show_menu(
            step_id="user",
            menu_options=[TRANSPORT_SOLARMAN, TRANSPORT_SERIAL, TRANSPORT_RTU_OVER_TCP, TRANSPORT_MODBUS_TCP],
        )

    async def _validate_and_create(self, data: dict[str, Any]) -> tuple[ConfigFlowResult | None, str | None]:
        profile = await self.hass.async_add_executor_job(load_profile, data[CONF_PROFILE])
        client = build_client(data, profile, controls=False)
        try:
            identity = await client.identify()
        except (OSError, TimeoutError, ModbusError) as err:
            _LOGGER.warning("Cannot talk to the inverter: %r", err)
            return None, "cannot_connect"
        finally:
            await client.close()
        if identity.inverter_type is None and not identity.serial:
            return None, "no_data"
        if profile.inverter_types and identity.inverter_type is not None:
            lo, hi = profile.inverter_types
            if not lo <= identity.inverter_type <= hi:
                _LOGGER.warning(
                    "Inverter type %s (%s) not in profile range %s-%s", identity.inverter_type, identity.kind, lo, hi
                )
        await self.async_set_unique_id(
            identity.serial or f"{data[CONF_TRANSPORT]}-{data.get(CONF_HOST) or data.get(CONF_DEVICE)}"
        )
        self._abort_if_unique_id_configured(updates=data)
        title = f"Inverter {identity.model_name or 'Afore'} {identity.serial or ''}".strip()
        return self.async_create_entry(title=title, data=data), None

    async def async_step_solarman(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Step 1 of 2: logger address. The serial number is asked in the next step."""
        if user_input is not None:
            self._solarman = {CONF_TRANSPORT: TRANSPORT_SOLARMAN, **user_input}
            self._discovered_serial = await self._discover_serial(user_input[CONF_HOST])
            return await self.async_step_solarman_logger()
        defaults = self._solarman
        schema = vol.Schema(
            {
                vol.Required(CONF_HOST, default=defaults.get(CONF_HOST, "")): str,
                vol.Required(CONF_PORT, default=defaults.get(CONF_PORT, DEFAULT_PORTS[TRANSPORT_SOLARMAN])): vol.Coerce(
                    int
                ),
            }
        )
        return self.async_show_form(step_id="solarman", data_schema=schema)

    async def _discover_serial(self, host: str) -> int | None:
        """Ask the logger for its serial (UDP 48899): unicast to the host first, then broadcast."""
        for target in (host, "255.255.255.255"):
            try:
                found = await discover(target)
            except OSError as err:
                _LOGGER.debug("Logger discovery towards %s failed: %r", target, err)
                continue
            match = [f for f in found if f.ip == host] or (found if target == host else [])
            if match:
                _LOGGER.debug("Logger %s answered discovery with serial %s", host, match[0].serial)
                return match[0].serial
        _LOGGER.info("Solarman logger at %s did not answer discovery; asking for the serial number", host)
        return None

    async def async_step_solarman_logger(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Step 2 of 2: logger serial number (prefilled when discovery found it), slave, profile."""
        errors: dict[str, str] = {}
        profiles = await self._profiles_list()
        if user_input is not None:
            serial = str(user_input.get(CONF_LOGGER_SERIAL, "")).strip()
            if not serial.isdigit() or not 0 < int(serial) <= 0xFFFFFFFF:
                errors[CONF_LOGGER_SERIAL] = "invalid_serial"
            else:
                data = {**self._solarman, **user_input, CONF_LOGGER_SERIAL: int(serial)}
                result, error = await self._validate_and_create(data)
                if result:
                    return result
                errors["base"] = "cannot_connect_solarman" if error == "cannot_connect" else (error or "unknown")
        defaults = user_input or {}
        serial_default = str(defaults.get(CONF_LOGGER_SERIAL) or self._discovered_serial or "")
        schema = vol.Schema(
            {
                vol.Required(CONF_LOGGER_SERIAL, default=serial_default): selector.TextSelector(),
                **_common_fields(profiles, defaults),
            }
        )
        if self._discovered_serial:
            discovery = f"✅ {self._discovered_serial}"
        else:
            discovery = "❌"
        return self.async_show_form(
            step_id="solarman_logger",
            data_schema=schema,
            errors=errors,
            description_placeholders={"host": self._solarman[CONF_HOST], "discovery": discovery},
        )

    async def _tcp_step(self, kind: str, user_input: dict[str, Any] | None) -> ConfigFlowResult:
        errors: dict[str, str] = {}
        profiles = await self._profiles_list()
        if user_input is not None:
            result, error = await self._validate_and_create({CONF_TRANSPORT: kind, **user_input})
            if result:
                return result
            errors["base"] = error or "unknown"
        defaults = user_input or {}
        schema = vol.Schema(
            {
                vol.Required(CONF_HOST, default=defaults.get(CONF_HOST, "")): str,
                vol.Required(CONF_PORT, default=defaults.get(CONF_PORT, DEFAULT_PORTS[kind])): vol.Coerce(int),
                **_common_fields(profiles, defaults),
            }
        )
        return self.async_show_form(step_id=kind, data_schema=schema, errors=errors)

    async def async_step_rtu_over_tcp(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        return await self._tcp_step(TRANSPORT_RTU_OVER_TCP, user_input)

    async def async_step_modbus_tcp(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        return await self._tcp_step(TRANSPORT_MODBUS_TCP, user_input)

    async def async_step_serial(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        errors: dict[str, str] = {}
        profiles = await self._profiles_list()
        if user_input is not None:
            data = {CONF_TRANSPORT: TRANSPORT_SERIAL, **user_input}
            data[CONF_BAUDRATE] = int(data[CONF_BAUDRATE])
            data[CONF_STOPBITS] = int(data[CONF_STOPBITS])
            result, error = await self._validate_and_create(data)
            if result:
                return result
            errors["base"] = error or "unknown"
        defaults = user_input or {}
        ports = await self.hass.async_add_executor_job(_list_serial_ports)
        schema = vol.Schema(
            {
                vol.Required(
                    CONF_DEVICE, default=defaults.get(CONF_DEVICE, ports[0] if ports else "/dev/ttyUSB0")
                ): selector.SelectSelector(
                    selector.SelectSelectorConfig(
                        options=ports, custom_value=True, mode=selector.SelectSelectorMode.DROPDOWN
                    )
                ),
                vol.Required(
                    CONF_BAUDRATE, default=str(defaults.get(CONF_BAUDRATE, DEFAULT_BAUDRATE))
                ): selector.SelectSelector(
                    selector.SelectSelectorConfig(options=BAUDRATES, mode=selector.SelectSelectorMode.DROPDOWN)
                ),
                vol.Required(CONF_PARITY, default=defaults.get(CONF_PARITY, "N")): vol.In(
                    {"N": "None", "E": "Even", "O": "Odd"}
                ),
                vol.Required(CONF_STOPBITS, default=str(defaults.get(CONF_STOPBITS, 1))): vol.In(["1", "2"]),
                **_common_fields(profiles, defaults),
            }
        )
        return self.async_show_form(step_id="serial", data_schema=schema, errors=errors)


class FortisOptionsFlow(OptionsFlow):
    async def async_step_init(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(data=user_input)
        options = self.config_entry.options
        schema = vol.Schema(
            {
                vol.Required(
                    CONF_SCAN_INTERVAL, default=options.get(CONF_SCAN_INTERVAL, DEFAULT_SCAN_INTERVAL)
                ): vol.All(vol.Coerce(int), vol.Range(min=5, max=600)),
                vol.Required(
                    CONF_CONTROLS, default=options.get(CONF_CONTROLS, self.config_entry.data.get(CONF_CONTROLS, False))
                ): bool,
            }
        )
        return self.async_show_form(step_id="init", data_schema=schema)
