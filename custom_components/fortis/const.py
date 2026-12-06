"""Constants for the Fortis / Afore inverter integration."""

from __future__ import annotations

from homeassistant.const import Platform

DOMAIN = "fortis"

PLATFORMS = [Platform.SENSOR, Platform.SELECT, Platform.NUMBER, Platform.SWITCH, Platform.TIME, Platform.BUTTON]

CONF_TRANSPORT = "transport"
CONF_LOGGER_SERIAL = "logger_serial"
CONF_SLAVE = "slave"
CONF_DEVICE = "device"
CONF_BAUDRATE = "baudrate"
CONF_PARITY = "parity"
CONF_STOPBITS = "stopbits"
CONF_PROFILE = "profile"
CONF_CONTROLS = "controls"
CONF_SCAN_INTERVAL = "scan_interval"

DEFAULT_PROFILE = "afore_hybrid_1p.yaml"
DEFAULT_SLAVE = 1
DEFAULT_BAUDRATE = 9600
DEFAULT_SCAN_INTERVAL = 10
DEFAULT_TIMEOUT = 5
