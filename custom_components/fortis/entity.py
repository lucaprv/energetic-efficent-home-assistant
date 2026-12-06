"""Base entity: one Home Assistant entity per profile item."""

from __future__ import annotations

from typing import Any

from homeassistant.const import EntityCategory
from homeassistant.helpers.update_coordinator import CoordinatorEntity

from .coordinator import FortisConfigEntry, FortisCoordinator
from .pyfortis import Item


class FortisEntity(CoordinatorEntity[FortisCoordinator]):
    _attr_has_entity_name = True

    def __init__(self, coordinator: FortisCoordinator, item: Item) -> None:
        super().__init__(coordinator)
        self.item = item
        serial = (coordinator.identity and coordinator.identity.serial) or coordinator.config_entry.entry_id
        self._attr_unique_id = f"{serial}_{item.key}"
        self._attr_name = item.name
        self._attr_icon = item.icon
        self._attr_entity_registry_enabled_default = item.enabled
        self._attr_device_info = coordinator.device_info
        if item.entity_category:
            self._attr_entity_category = EntityCategory(item.entity_category)

    @property
    def value(self) -> Any:
        return (self.coordinator.data or {}).get(self.item.key)

    @property
    def available(self) -> bool:
        return super().available and (self.item.platform == "button" or self.item.key in (self.coordinator.data or {}))


def items_for(entry: FortisConfigEntry, *platforms: str) -> list[Item]:
    return [i for i in entry.runtime_data.client.items if i.platform in platforms]
