"""Sensors showing each wearable's newest values.

They have no state class on purpose. Readings arrive late, so Home Assistant's automatic
statistics would file them under the wrong hour. The hub imports correct ones instead.
"""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass
from datetime import datetime

from homeassistant.components.sensor import (
    SensorDeviceClass,
    SensorEntity,
    SensorEntityDescription,
)
from homeassistant.const import PERCENTAGE, EntityCategory, UnitOfEnergy
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.util import dt as dt_util

from . import LocalWearableConfigEntry
from .const import BLOOD_OXYGEN, DOMAIN, HEART_RATE, SIGNAL_NEW_WEARABLE, SIGNAL_UPDATE, STEPS
from .hub import Hub, Snapshot
from .store import Reading


def _value(reading: Reading | None) -> int | None:
    return reading.value if reading else None


@dataclass(frozen=True, kw_only=True)
class WearableSensorDescription(SensorEntityDescription):
    """How to read a sensor from a snapshot."""

    value: Callable[[Snapshot], int | datetime | None]
    reading: Callable[[Snapshot], Reading | None] = lambda _: None


SENSORS = (
    WearableSensorDescription(
        key=HEART_RATE,
        translation_key=HEART_RATE,
        native_unit_of_measurement="bpm",
        value=lambda s: _value(s.heart_rate),
        reading=lambda s: s.heart_rate,
    ),
    WearableSensorDescription(
        key="steps_today",
        translation_key="steps_today",
        native_unit_of_measurement=STEPS,
        value=lambda s: s.steps_today,
    ),
    WearableSensorDescription(
        key="active_energy_today",
        translation_key="active_energy_today",
        device_class=SensorDeviceClass.ENERGY,
        native_unit_of_measurement=UnitOfEnergy.KILO_JOULE,
        value=lambda s: s.active_energy_today,
    ),
    WearableSensorDescription(
        key=BLOOD_OXYGEN,
        translation_key=BLOOD_OXYGEN,
        native_unit_of_measurement=PERCENTAGE,
        value=lambda s: _value(s.blood_oxygen),
        reading=lambda s: s.blood_oxygen,
    ),
    WearableSensorDescription(
        key="battery",
        device_class=SensorDeviceClass.BATTERY,
        native_unit_of_measurement=PERCENTAGE,
        entity_category=EntityCategory.DIAGNOSTIC,
        value=lambda s: s.wearable.battery,
    ),
    WearableSensorDescription(
        key="last_sync",
        translation_key="last_sync",
        device_class=SensorDeviceClass.TIMESTAMP,
        entity_category=EntityCategory.DIAGNOSTIC,
        value=lambda s: (
            dt_util.utc_from_timestamp(s.wearable.last_sync) if s.wearable.last_sync else None
        ),
    ),
)


async def async_setup_entry(
    hass: HomeAssistant,
    entry: LocalWearableConfigEntry,
    async_add_entities: AddConfigEntryEntitiesCallback,
) -> None:
    hub = entry.runtime_data

    @callback
    def add(wearable_id: int) -> None:
        async_add_entities(WearableSensor(hub, wearable_id, sensor) for sensor in SENSORS)

    for wearable_id in hub.snapshots:
        add(wearable_id)
    entry.async_on_unload(async_dispatcher_connect(hass, SIGNAL_NEW_WEARABLE, add))


class WearableSensor(SensorEntity):
    """One value from one wearable."""

    _attr_has_entity_name = True
    _attr_should_poll = False
    entity_description: WearableSensorDescription

    def __init__(self, hub: Hub, wearable_id: int, description: WearableSensorDescription) -> None:
        wearable = hub.snapshots[wearable_id].wearable
        self.entity_description = description
        self._hub = hub
        self._wearable_id = wearable_id
        self._attr_unique_id = f"{wearable_id}_{description.key}"
        self._attr_device_info = DeviceInfo(
            identifiers={(DOMAIN, str(wearable_id))},
            name=f"{wearable.owner} ring",
            sw_version=wearable.firmware,
        )

    async def async_added_to_hass(self) -> None:
        signal = SIGNAL_UPDATE.format(self._wearable_id)
        self.async_on_remove(async_dispatcher_connect(self.hass, signal, self.async_write_ha_state))

    @property
    def _snapshot(self) -> Snapshot | None:
        return self._hub.snapshots.get(self._wearable_id)

    @property
    def available(self) -> bool:
        return self._snapshot is not None

    @property
    def native_value(self) -> int | datetime | None:
        return self.entity_description.value(self._snapshot) if self._snapshot else None

    @property
    def extra_state_attributes(self) -> dict[str, datetime] | None:
        reading = self.entity_description.reading(self._snapshot) if self._snapshot else None
        return {"measured_at": dt_util.utc_from_timestamp(reading.at)} if reading else None
