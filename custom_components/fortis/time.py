"""Time entities (charge / discharge schedule slots)."""

from __future__ import annotations

import datetime as dt

from homeassistant.components.time import TimeEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    async_add_entities(FortisTime(entry.runtime_data, item) for item in items_for(entry, "time"))


class FortisTime(FortisEntity, TimeEntity):
    @property
    def native_value(self) -> dt.time | None:
        return self.value

    async def async_set_value(self, value: dt.time) -> None:
        await self.coordinator.async_write(self.item.key, value)
