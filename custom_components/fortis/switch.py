"""Switch entities (on/off commands and function-enable bits)."""

from __future__ import annotations

from typing import Any

from homeassistant.components.switch import SwitchEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    async_add_entities(FortisSwitch(entry.runtime_data, item) for item in items_for(entry, "switch"))


class FortisSwitch(FortisEntity, SwitchEntity):
    @property
    def is_on(self) -> bool | None:
        return self.value

    async def async_turn_on(self, **kwargs: Any) -> None:
        await self.coordinator.async_write(self.item.key, True)

    async def async_turn_off(self, **kwargs: Any) -> None:
        await self.coordinator.async_write(self.item.key, False)
