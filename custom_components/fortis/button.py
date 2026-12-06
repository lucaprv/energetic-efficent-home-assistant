"""Button entities (one-shot commands)."""

from __future__ import annotations

from homeassistant.components.button import ButtonDeviceClass, ButtonEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    async_add_entities(FortisButton(entry.runtime_data, item) for item in items_for(entry, "button"))


class FortisButton(FortisEntity, ButtonEntity):
    def __init__(self, coordinator, item) -> None:
        super().__init__(coordinator, item)
        if item.key == "restart":
            self._attr_device_class = ButtonDeviceClass.RESTART

    async def async_press(self) -> None:
        await self.coordinator.async_write(self.item.key, None)
