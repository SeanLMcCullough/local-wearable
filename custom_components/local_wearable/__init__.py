"""Local Wearable: readings from smart rings, uploaded by the phone app."""

from __future__ import annotations

from datetime import datetime

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.event import async_track_time_change
from homeassistant.helpers.typing import ConfigType

from .api import IngestView, StatusView
from .const import DATABASE, DOMAIN
from .dashboard import async_setup_dashboard
from .hub import Hub
from .store import Store

CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)
PLATFORMS = [Platform.BINARY_SENSOR, Platform.SENSOR]

type LocalWearableConfigEntry = ConfigEntry[Hub]


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    hass.http.register_view(StatusView())
    hass.http.register_view(IngestView())
    await async_setup_dashboard(hass)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: LocalWearableConfigEntry) -> bool:
    store = await hass.async_add_executor_job(Store, hass.config.path(DATABASE))
    hub = Hub(hass, store)
    await hub.async_load()
    entry.runtime_data = hub

    async def refresh(_now: datetime) -> None:
        await hub.async_refresh()

    # Includes midnight, when the daily totals start again.
    every_10_minutes = async_track_time_change(hass, refresh, minute=range(0, 60, 10), second=0)
    entry.async_on_unload(every_10_minutes)
    entry.async_create_background_task(hass, hub.async_import_all_sleep(), f"{DOMAIN} sleep")
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    return True


async def async_unload_entry(hass: HomeAssistant, entry: LocalWearableConfigEntry) -> bool:
    if unloaded := await hass.config_entries.async_unload_platforms(entry, PLATFORMS):
        await hass.async_add_executor_job(entry.runtime_data.store.close)
    return unloaded


async def async_remove_config_entry_device(
    hass: HomeAssistant, entry: LocalWearableConfigEntry, device: dr.DeviceEntry
) -> bool:
    """Deleting a device also deletes its readings and statistics."""
    for domain, identifier in device.identifiers:
        if domain == DOMAIN:
            await entry.runtime_data.async_delete(int(identifier))
    return True
