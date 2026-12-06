"""Select entities (enumerated settings)."""

from __future__ import annotations

from homeassistant.components.select import SelectEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import FortisConfigEntry
from .entity import FortisEntity, items_for


async def async_setup_entry(
    hass: HomeAssistant, entry: FortisConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    async_add_entities(FortisSelect(entry.runtime_data, item) for item in items_for(entry, "select"))


class FortisSelect(FortisEntity, SelectEntity):
    def __init__(self, coordinator, item) -> None:
        super().__init__(coordinator, item)
        self._attr_options = item.options

    @property
    def current_option(self) -> str | None:
        return self.value if self.value in self._attr_options else None

    async def async_select_option(self, option: str) -> None:
        await self.coordinator.async_write(self.item.key, option)
