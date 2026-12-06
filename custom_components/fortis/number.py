"""Number entities (numeric settings)."""

from __future__ import annotations

from homeassistant.components.number import NumberDeviceClass, NumberEntity, NumberMode
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for

FALLBACK_MAX = 10000


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    async_add_entities(FortisNumber(entry.runtime_data, item) for item in items_for(entry, "number"))


class FortisNumber(FortisEntity, NumberEntity):
    _attr_mode = NumberMode.BOX

    def __init__(self, coordinator, item) -> None:
        super().__init__(coordinator, item)
        self._attr_native_unit_of_measurement = item.unit
        if item.device_class:
            self._attr_device_class = NumberDeviceClass(item.device_class)
        maximum = item.max
        if maximum == "rated_power":
            maximum = (coordinator.identity and coordinator.identity.rated_power) or FALLBACK_MAX
        self._attr_native_min_value = float(item.min if item.min is not None else 0)
        self._attr_native_max_value = float(maximum if maximum is not None else 65535 * item.scale)
        self._attr_native_step = float(item.step or item.scale)

    @property
    def native_value(self) -> float | None:
        return self.value

    async def async_set_native_value(self, value: float) -> None:
        await self.coordinator.async_write(self.item.key, value)
