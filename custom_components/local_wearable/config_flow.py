"""Setup. There is nothing to configure: devices appear when the app first uploads."""

from __future__ import annotations

from typing import Any

from homeassistant.config_entries import ConfigFlow, ConfigFlowResult

from .const import DOMAIN


class LocalWearableConfigFlow(ConfigFlow, domain=DOMAIN):
    """One confirmation step."""

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is None:
            return self.async_show_form(step_id="user")
        return self.async_create_entry(title="Local Wearable", data={})
