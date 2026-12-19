"""What every entity of a wearable has in common."""

from __future__ import annotations

from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity import Entity

from .const import DOMAIN, SIGNAL_UPDATE
from .hub import Hub, Snapshot


class WearableEntity(Entity):
    """Follows one wearable's snapshot."""

    _attr_has_entity_name = True
    _attr_should_poll = False

    def __init__(self, hub: Hub, wearable_id: int, key: str) -> None:
        wearable = hub.snapshots[wearable_id].wearable
        self._hub = hub
        self._wearable_id = wearable_id
        self._attr_unique_id = f"{wearable_id}_{key}"
        self._attr_device_info = DeviceInfo(
            identifiers={(DOMAIN, str(wearable_id))},
            name=f"{wearable.owner} ring",
            sw_version=wearable.firmware,
        )

    async def async_added_to_hass(self) -> None:
        signal = SIGNAL_UPDATE.format(self._wearable_id)
        self.async_on_remove(async_dispatcher_connect(self.hass, signal, self.async_write_ha_state))

    @property
    def snapshot(self) -> Snapshot | None:
        return self._hub.snapshots.get(self._wearable_id)

    @property
    def available(self) -> bool:
        return self.snapshot is not None
