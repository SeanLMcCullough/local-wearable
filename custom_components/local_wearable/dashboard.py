"""The ready-made dashboard: serves its script and tells it which rings to show."""

from __future__ import annotations

from pathlib import Path
from typing import Any

import voluptuous as vol
from homeassistant.components import websocket_api
from homeassistant.components.frontend import add_extra_js_url
from homeassistant.components.http import StaticPathConfig
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import entity_registry as er
from homeassistant.loader import async_get_integration

from .const import DOMAIN
from .hub import Snapshot, loaded_hub, statistic_id

ENTITIES = (
    "heart_rate",
    "steps_today",
    "sleep_last_night",
    "active_energy_today",
    "blood_oxygen",
    "battery",
    "last_sync",
)


async def async_setup_dashboard(hass: HomeAssistant) -> None:
    url = f"/{DOMAIN}/dashboard.js"
    script = Path(__file__).parent / "frontend" / "dashboard.js"
    await hass.http.async_register_static_paths([StaticPathConfig(url, str(script), True)])
    integration = await async_get_integration(hass, DOMAIN)
    # The version makes browsers fetch the new script after an update.
    add_extra_js_url(hass, f"{url}?v={integration.version}")
    websocket_api.async_register_command(hass, websocket_wearables)


@websocket_api.websocket_command(
    {
        vol.Required("type"): f"{DOMAIN}/wearables",
        vol.Optional("everyone", default=False): bool,
    }
)
@callback
def websocket_wearables(
    hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict[str, Any]
) -> None:
    """List the rings the signed-in person uploads from, or everyone's if asked."""
    hub = loaded_hub(hass)
    if hub is None:
        connection.send_error(msg["id"], websocket_api.ERR_NOT_FOUND, "Not set up")
        return
    registry = er.async_get(hass)

    def describe(snapshot: Snapshot) -> dict[str, Any]:
        wearable = snapshot.wearable
        return {
            "owner": wearable.owner,
            "entities": {
                key: registry.async_get_entity_id(Platform.SENSOR, DOMAIN, f"{wearable.id}_{key}")
                for key in ENTITIES
            },
            "statistics": {metric: statistic_id(wearable, metric) for metric in snapshot.metrics},
        }

    shown = [
        snapshot
        for snapshot in hub.snapshots.values()
        if msg["everyone"] or snapshot.wearable.user_id == connection.user.id
    ]
    shown.sort(key=lambda snapshot: snapshot.wearable.owner.casefold())
    connection.send_result(msg["id"], [describe(snapshot) for snapshot in shown])
