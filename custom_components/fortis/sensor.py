"""Sensors (read-only registers)."""

from __future__ import annotations

from typing import Any

from homeassistant.components.sensor import SensorDeviceClass, SensorEntity, SensorStateClass
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for

MAX_STATE = 255


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    coordinator = entry.runtime_data
    async_add_entities(FortisSensor(coordinator, item) for item in items_for(entry, "sensor"))


class FortisSensor(FortisEntity, SensorEntity):
    def __init__(self, coordinator, item) -> None:
        super().__init__(coordinator, item)
        self._attr_native_unit_of_measurement = item.unit
        if item.device_class:
            self._attr_device_class = SensorDeviceClass(item.device_class)
        if item.state_class:
            self._attr_state_class = SensorStateClass(item.state_class)
        if item.lookup:
            self._attr_device_class = SensorDeviceClass.ENUM
            self._attr_options = item.options
        if item.scale != 1 and item.precision is None:
            digits = len(f"{item.scale:.6f}".rstrip("0").split(".")[1])
            self._attr_suggested_display_precision = digits

    @property
    def native_value(self) -> Any:
        value = self.value
        if self.item.type == "faults":
            if value is None:
                return None
            text = ", ".join(value) if value else "OK"
            return text if len(text) <= MAX_STATE else text[: MAX_STATE - 3] + "..."
        if self.item.lookup and value not in self._attr_options:
            return None
        return value

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        if self.item.type == "faults":
            return {"active": self.value or []}
        if self.item.lookup and self.value not in self._attr_options and self.value is not None:
            return {"raw": self.value}
        if self.item.description:
            return {"description": self.item.description}
        return None
