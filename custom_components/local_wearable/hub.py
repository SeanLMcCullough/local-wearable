"""Takes in readings and keeps entities and statistics up to date."""

from __future__ import annotations

import asyncio
from dataclasses import dataclass

from homeassistant.components.recorder import get_instance
from homeassistant.components.recorder.models import (
    StatisticData,
    StatisticMeanType,
    StatisticMetaData,
)
from homeassistant.components.recorder.statistics import async_add_external_statistics
from homeassistant.const import PERCENTAGE, UnitOfEnergy
from homeassistant.core import HomeAssistant
from homeassistant.helpers.dispatcher import async_dispatcher_send
from homeassistant.util import dt as dt_util
from homeassistant.util import slugify

from .const import (
    ACTIVE_ENERGY,
    BLOOD_OXYGEN,
    DOMAIN,
    HEART_RATE,
    SIGNAL_NEW_WEARABLE,
    SIGNAL_UPDATE,
    STEPS,
)
from .store import Reading, Store, Wearable


@dataclass(frozen=True)
class Statistic:
    """How a metric appears in long-term statistics."""

    name: str
    unit: str
    unit_class: str | None = None
    is_total: bool = False
    zero_if: str | None = None
    """A metric whose readings show that an hour without any of this one was really zero."""


STATISTICS = {
    HEART_RATE: Statistic("heart rate", "bpm"),
    BLOOD_OXYGEN: Statistic("blood oxygen", PERCENTAGE, unit_class="unitless"),
    STEPS: Statistic("steps", "steps", is_total=True, zero_if=HEART_RATE),
    ACTIVE_ENERGY: Statistic(
        "active energy", UnitOfEnergy.KILO_JOULE, unit_class="energy", is_total=True
    ),
}


@dataclass(frozen=True)
class Snapshot:
    """What a wearable's entities show."""

    wearable: Wearable
    heart_rate: Reading | None
    blood_oxygen: Reading | None
    steps_today: int | None
    """None if the ring hasn't been worn yet today, which is different from 0."""
    active_energy_today: int | None
    """In kJ. None unless the person sends energy estimates."""
    metrics: tuple[str, ...]
    """Those with long-term statistics so far."""


class Hub:
    """Shared by the API and the entities."""

    def __init__(self, hass: HomeAssistant, store: Store) -> None:
        self.hass = hass
        self.store = store
        self.snapshots: dict[int, Snapshot] = {}
        self._ingest_lock = asyncio.Lock()

    async def async_load(self) -> None:
        for wearable in await self.hass.async_add_executor_job(self.store.wearables):
            self.snapshots[wearable.id] = await self._async_snapshot(wearable)

    async def async_refresh(self) -> None:
        """Start a new day for daily totals."""
        for snapshot in list(self.snapshots.values()):
            await self._async_publish(snapshot.wearable)

    async def async_ingest(
        self,
        user_id: str,
        owner: str,
        address: str,
        firmware: str | None,
        battery: int | None,
        last_sync: int | None,
        readings: list[Reading],
    ) -> None:
        async with self._ingest_lock:
            wearable = await self.hass.async_add_executor_job(
                self.store.save_wearable,
                user_id,
                address,
                owner,
                slugify,
                firmware,
                battery,
                last_sync,
            )
            changed = await self.hass.async_add_executor_job(self.store.add, wearable.id, readings)
            if HEART_RATE in changed and wearable.id in self.snapshots:
                # Knowing when the ring was worn can turn missing hours of steps into zeros.
                if STEPS in self.snapshots[wearable.id].metrics:
                    since = changed[HEART_RATE]
                    changed[STEPS] = min(since, changed.get(STEPS, since))
            for metric, since in changed.items():
                await self._async_import_statistics(wearable, metric, since)
            await self._async_publish(wearable)

    async def async_delete(self, wearable_id: int) -> None:
        """Forget a wearable, with its readings and statistics."""
        async with self._ingest_lock:
            snapshot = self.snapshots.pop(wearable_id, None)
            await self.hass.async_add_executor_job(self.store.delete_wearable, wearable_id)
        if snapshot:
            ids = [statistic_id(snapshot.wearable, metric) for metric in STATISTICS]
            get_instance(self.hass).async_clear_statistics(ids)

    async def _async_publish(self, wearable: Wearable) -> None:
        is_new = wearable.id not in self.snapshots
        self.snapshots[wearable.id] = await self._async_snapshot(wearable)
        signal = SIGNAL_NEW_WEARABLE if is_new else SIGNAL_UPDATE.format(wearable.id)
        async_dispatcher_send(self.hass, signal, *([wearable.id] if is_new else []))

    async def _async_snapshot(self, wearable: Wearable) -> Snapshot:
        midnight = int(dt_util.start_of_local_day().timestamp())

        def read() -> Snapshot:

            def today(metric: str) -> int | None:
                known = self.store.has_any(wearable.id, (HEART_RATE, STEPS, metric), midnight)
                return self.store.total(wearable.id, metric, midnight) if known else None

            sends_energy = self.store.latest(wearable.id, ACTIVE_ENERGY) is not None
            return Snapshot(
                wearable,
                self.store.latest(wearable.id, HEART_RATE),
                self.store.latest(wearable.id, BLOOD_OXYGEN),
                today(STEPS),
                today(ACTIVE_ENERGY) if sends_energy else None,
                tuple(m for m in STATISTICS if self.store.latest(wearable.id, m)),
            )

        return await self.hass.async_add_executor_job(read)

    async def _async_import_statistics(self, wearable: Wearable, metric: str, since: int) -> None:
        """Rewrite every hour from `since`, because late readings change later running totals."""
        statistic = STATISTICS.get(metric)
        if statistic is None:
            return
        hours = await self.hass.async_add_executor_job(
            self.store.hours, wearable.id, metric, since, statistic.zero_if
        )
        metadata = StatisticMetaData(
            mean_type=StatisticMeanType.NONE
            if statistic.is_total
            else StatisticMeanType.ARITHMETIC,
            has_sum=statistic.is_total,
            name=f"{wearable.owner} {statistic.name}",
            source=DOMAIN,
            statistic_id=statistic_id(wearable, metric),
            unit_class=statistic.unit_class,
            unit_of_measurement=statistic.unit,
        )
        if statistic.is_total:
            data = [
                StatisticData(
                    start=dt_util.utc_from_timestamp(hour.start),
                    state=hour.total,
                    sum=hour.running_total,
                )
                for hour in hours
            ]
        else:
            data = [
                StatisticData(
                    start=dt_util.utc_from_timestamp(hour.start),
                    mean=hour.mean,
                    min=hour.low,
                    max=hour.high,
                )
                for hour in hours
            ]
        async_add_external_statistics(self.hass, metadata, data)


def loaded_hub(hass: HomeAssistant) -> Hub | None:
    entries = hass.config_entries.async_loaded_entries(DOMAIN)
    return entries[0].runtime_data if entries else None


def statistic_id(wearable: Wearable, metric: str) -> str:
    return f"{DOMAIN}:{wearable.slug}_{metric}"
