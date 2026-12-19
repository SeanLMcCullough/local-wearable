"""Whether each wearer seems to be asleep."""

from __future__ import annotations

from homeassistant.components.binary_sensor import BinarySensorEntity
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from . import LocalWearableConfigEntry
from .const import SIGNAL_NEW_WEARABLE
from .entity import WearableEntity


async def async_setup_entry(
    hass: HomeAssistant,
    entry: LocalWearableConfigEntry,
    async_add_entities: AddConfigEntryEntitiesCallback,
) -> None:
    hub = entry.runtime_data

    @callback
    def add(wearable_id: int) -> None:
        async_add_entities([AsleepSensor(hub, wearable_id, "asleep")])

    for wearable_id in hub.snapshots:
        add(wearable_id)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_NEW_WEARABLE, add))


class AsleepSensor(WearableEntity, BinarySensorEntity):
    """Suits morning routines. The ring notices sleep too late to turn the lights off."""

    _attr_translation_key = "asleep"

    @property
    def is_on(self) -> bool | None:
        return self.snapshot.is_asleep if self.snapshot else None
