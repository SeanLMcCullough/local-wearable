"""Sensors showing each wearable's newest values.

They have no state class on purpose. Readings arrive late, so Home Assistant's automatic
statistics would file them under the wrong hour. The hub imports correct ones instead.
"""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass
from datetime import datetime
from typing import Any

from homeassistant.components.sensor import (
    SensorDeviceClass,
    SensorEntity,
    SensorEntityDescription,
)
from homeassistant.const import PERCENTAGE, EntityCategory, UnitOfEnergy, UnitOfTime
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.util import dt as dt_util

from . import LocalWearableConfigEntry
from .const import BLOOD_OXYGEN, HEART_RATE, SIGNAL_NEW_WEARABLE, STEPS
from .entity import WearableEntity
from .hub import Hub, Snapshot
from .sleep import Night
from .store import Reading


def _value(reading: Reading | None) -> int | None:
    return reading.value if reading else None


def _measured_at(reading: Reading | None) -> dict[str, Any] | None:
    return {"measured_at": dt_util.utc_from_timestamp(reading.at)} if reading else None


def _night(night: Night | None) -> dict[str, Any] | None:
    if night is None:
        return None
    return {
        "fell_asleep": dt_util.utc_from_timestamp(night.fell_asleep),
        "woke_up": dt_util.utc_from_timestamp(night.woke_up),
        "minutes_awake": night.minutes_awake,
    }


@dataclass(frozen=True, kw_only=True)
class WearableSensorDescription(SensorEntityDescription):
    """How to read a sensor from a snapshot."""

    value: Callable[[Snapshot], int | datetime | None]
    attributes: Callable[[Snapshot], dict[str, Any] | None] = lambda _: None


SENSORS = (
    WearableSensorDescription(
        key=HEART_RATE,
        translation_key=HEART_RATE,
        native_unit_of_measurement="bpm",
        value=lambda s: _value(s.heart_rate),
        attributes=lambda s: _measured_at(s.heart_rate),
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
        key="sleep_last_night",
        translation_key="sleep_last_night",
        device_class=SensorDeviceClass.DURATION,
        native_unit_of_measurement=UnitOfTime.MINUTES,
        suggested_unit_of_measurement=UnitOfTime.HOURS,
        suggested_display_precision=1,
        value=lambda s: s.last_night.minutes_asleep if s.last_night else None,
        attributes=lambda s: _night(s.last_night),
    ),
    WearableSensorDescription(
        key=BLOOD_OXYGEN,
        translation_key=BLOOD_OXYGEN,
        native_unit_of_measurement=PERCENTAGE,
        value=lambda s: _value(s.blood_oxygen),
        attributes=lambda s: _measured_at(s.blood_oxygen),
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


class WearableSensor(WearableEntity, SensorEntity):
    """One value from one wearable."""

    entity_description: WearableSensorDescription

    def __init__(self, hub: Hub, wearable_id: int, description: WearableSensorDescription) -> None:
        super().__init__(hub, wearable_id, description.key)
        self.entity_description = description

    @property
    def native_value(self) -> int | datetime | None:
        return self.entity_description.value(self.snapshot) if self.snapshot else None

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        return self.entity_description.attributes(self.snapshot) if self.snapshot else None
