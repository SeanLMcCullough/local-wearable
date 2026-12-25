"""The HTTP API the app uploads to.

Home Assistant checks the access token and supplies the user, so each person's readings
are filed under their own account and nobody can upload as someone else.
"""

from __future__ import annotations

from http import HTTPStatus

import voluptuous as vol
from aiohttp import web
from homeassistant.auth.models import User
from homeassistant.components.http import KEY_HASS, KEY_HASS_USER, HomeAssistantView
from homeassistant.components.http.data_validator import RequestDataValidator
from homeassistant.core import HomeAssistant
from homeassistant.util import dt as dt_util

from .const import DOMAIN, HEART_RATE, METRICS
from .hub import loaded_hub
from .store import Reading

MAX_READINGS = 2000
ONE_DAY = 86400
TIME = vol.All(int, vol.Range(min=1_500_000_000, max=10_000_000_000))

INGEST = vol.Schema(
    {
        vol.Required("ring"): vol.Schema(
            {
                vol.Required("address"): vol.All(str, vol.Match(r"^([0-9A-F]{2}:){5}[0-9A-F]{2}$")),
                vol.Optional("firmware"): vol.Any(None, vol.All(str, vol.Length(max=40))),
                vol.Optional("battery"): vol.Any(None, vol.All(int, vol.Range(min=0, max=100))),
                vol.Optional("last_sync"): vol.Any(None, TIME),
            },
            extra=vol.REMOVE_EXTRA,
        ),
        vol.Required("readings"): vol.All(
            [
                vol.Schema(
                    {
                        vol.Required("metric"): str,
                        vol.Required("at"): TIME,
                        vol.Required("value"): vol.All(int, vol.Range(min=0, max=100_000)),
                    },
                    extra=vol.REMOVE_EXTRA,
                )
            ],
            vol.Length(max=MAX_READINGS),
        ),
    },
    extra=vol.REMOVE_EXTRA,
)


PLAUSIBLE_BPM = range(25, 241)


def is_plausible(reading: dict) -> bool:
    """Older app versions sent 255 for heart rate slots the ring never measured."""
    return reading["metric"] != HEART_RATE or reading["value"] in PLAUSIBLE_BPM


def owner_name(hass: HomeAssistant, user: User) -> str:
    """The name of the user's person, or of the user if they have none."""
    for person in hass.states.async_all("person"):
        if person.attributes.get("user_id") == user.id:
            return person.name
    return user.name or "Wearable"


class StatusView(HomeAssistantView):
    """Lets the app check its address and token."""

    url = f"/api/{DOMAIN}/status"
    name = f"api:{DOMAIN}:status"

    async def get(self, request: web.Request) -> web.Response:
        hass = request.app[KEY_HASS]
        if loaded_hub(hass) is None:
            return self.json_message("Not set up", HTTPStatus.SERVICE_UNAVAILABLE)
        return self.json({"owner": owner_name(hass, request[KEY_HASS_USER])})


class IngestView(HomeAssistantView):
    """Takes a batch of readings. Sending the same batch twice is harmless."""

    url = f"/api/{DOMAIN}/ingest"
    name = f"api:{DOMAIN}:ingest"

    @RequestDataValidator(INGEST)
    async def post(self, request: web.Request, data: dict) -> web.Response:
        hass = request.app[KEY_HASS]
        hub = loaded_hub(hass)
        if hub is None:
            return self.json_message("Not set up", HTTPStatus.SERVICE_UNAVAILABLE)
        user = request[KEY_HASS_USER]
        latest_allowed = dt_util.utcnow().timestamp() + ONE_DAY
        # Skip what we don't understand instead of refusing the batch, which would block the
        # app's queue for good if it is newer than this integration.
        readings = [
            Reading(**reading)
            for reading in data["readings"]
            if reading["metric"] in METRICS
            and reading["at"] <= latest_allowed
            and is_plausible(reading)
        ]
        ring = data["ring"]
        await hub.async_ingest(
            user.id,
            owner_name(hass, user),
            ring["address"],
            ring.get("firmware"),
            ring.get("battery"),
            ring.get("last_sync"),
            readings,
        )
        return self.json({"accepted": len(readings)})
