"""Lets a conversation assistant look up readings.

It only sees people whose sensors are exposed to it. Home Assistant doesn't expose them unless
someone chooses to, which matters because an assistant may run in somebody's cloud.
"""

from __future__ import annotations

from typing import override

import probatio
from homeassistant.components.homeassistant import async_should_expose
from homeassistant.components.llm import LLMTools
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.llm import (
    LLM_API_ASSIST,
    LLMContext,
    Tool,
    ToolAnnotations,
    ToolInput,
    ToolResult,
)
from homeassistant.util import dt as dt_util

from .const import ACTIVE_ENERGY, BLOOD_OXYGEN, DOMAIN, HEART_RATE, SLEEP, STEPS
from .hub import Hub, loaded_hub
from .lookup import PERIODS, READINGS, look_up

SENSORS = {
    HEART_RATE: "heart_rate",
    STEPS: "steps_today",
    SLEEP: "sleep_last_night",
    BLOOD_OXYGEN: "blood_oxygen",
    ACTIVE_ENERGY: "active_energy_today",
}
"""The sensor to expose for each kind of reading."""

PROMPT = (
    "For questions about a person's heart rate, steps, sleep, blood oxygen or active energy over "
    f"time, call {DOMAIN}__get_readings and report only the numbers it returns. They come from a "
    "consumer ring, so never diagnose. If someone is worried about their health, suggest a doctor."
)


class GetReadingsTool(Tool):
    """Averages, totals, highs and lows for one person."""

    name = f"{DOMAIN}__get_readings"
    title = "Get wearable readings"
    description = (
        "Get a person's readings from their smart ring, with averages already worked out. "
        "For last night's sleep, use the period today."
    )
    annotations = ToolAnnotations(
        read_only=True, destructive=False, idempotent=True, open_world=False
    )
    integration = DOMAIN

    def __init__(self, hub: Hub, allowed: dict[str, dict[str, int]]) -> None:
        self._hub = hub
        self._allowed = allowed
        shared = {reading for readings in allowed.values() for reading in readings}
        self.parameters = probatio.Schema(
            {
                probatio.Required("person"): probatio.In(sorted(allowed)),
                probatio.Required("reading"): probatio.In([r for r in READINGS if r in shared]),
                probatio.Required("period"): probatio.In(list(PERIODS)),
            }
        )

    @override
    async def async_call(
        self, hass: HomeAssistant, tool_input: ToolInput, llm_context: LLMContext
    ) -> ToolResult:
        data = self.parameters(tool_input.tool_args)
        person, reading, period = data["person"], data["reading"], data["period"]
        wearable_id = self._allowed[person].get(reading)
        if wearable_id is None:
            return ToolResult(data={"error": f"{person} doesn't share {reading}"}, error=True)
        found = await hass.async_add_executor_job(
            look_up,
            self._hub.store,
            wearable_id,
            reading,
            period,
            dt_util.now().date(),
            dt_util.get_default_time_zone(),
        )
        return ToolResult(data={"person": person, "reading": reading, "period": period, **found})


@callback
def async_get_tools(hass: HomeAssistant, llm_context: LLMContext, api_id: str) -> LLMTools | None:
    hub = loaded_hub(hass)
    if api_id != LLM_API_ASSIST or hub is None:
        return None
    registry = er.async_get(hass)
    allowed: dict[str, dict[str, int]] = {}
    # If someone has had two rings, the one that synced last wins.
    for snapshot in sorted(hub.snapshots.values(), key=lambda s: s.wearable.last_sync or 0):
        wearable = snapshot.wearable
        for reading, key in SENSORS.items():
            entity = registry.async_get_entity_id(Platform.SENSOR, DOMAIN, f"{wearable.id}_{key}")
            if entity and async_should_expose(hass, llm_context.assistant, entity):
                allowed.setdefault(wearable.owner, {})[reading] = wearable.id
    return LLMTools([GetReadingsTool(hub, allowed)], PROMPT) if allowed else None
