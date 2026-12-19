"""Answers questions about past readings with plain arithmetic.

Language models are bad at sums, so an assistant picks what to look up and this works it out.
No Home Assistant imports, so it can be tested alone.
"""

from __future__ import annotations

from datetime import date, datetime, time, timedelta, tzinfo
from typing import Any

from .const import ACTIVE_ENERGY, BLOOD_OXYGEN, HEART_RATE, SLEEP, SLEEP_STAGE, STEPS
from .sleep import longest_sleep, night_window
from .store import Store

READINGS = (HEART_RATE, STEPS, SLEEP, BLOOD_OXYGEN, ACTIVE_ENERGY)

PERIODS = {
    "today": (0, 0),
    "yesterday": (1, 1),
    "last_7_days": (7, 1),
    "last_30_days": (30, 1),
}
"""How many days ago each starts and ends. Today is left out of the longer ones, because an
unfinished day would pull the average down."""

UNITS = {
    HEART_RATE: "bpm",
    STEPS: "steps",
    SLEEP: "hours",
    BLOOD_OXYGEN: "%",
    ACTIVE_ENERGY: "kJ above resting, roughly estimated",
}

NIGHT_ENDS = time(6)


def look_up(
    store: Store, wearable_id: int, reading: str, period: str, today: date, zone: tzinfo
) -> dict[str, Any]:
    """What a person's readings were over a period, ready for an assistant to put into words."""
    first, last = (today - timedelta(days=ago) for ago in PERIODS[period])
    days = [first + timedelta(days=i) for i in range((last - first).days + 1)]
    answer: dict[str, Any] = {
        "from": first.isoformat(),
        "to": last.isoformat(),
        "unit": UNITS[reading],
    }
    if reading == SLEEP:
        found = _sleep(store, wearable_id, days, zone)
    elif reading in (STEPS, ACTIVE_ENERGY):
        found = _totals(store, wearable_id, reading, days, zone)
    else:
        found = _levels(store, wearable_id, reading, days, zone)
    if not found:
        return {**answer, "result": "No readings. The ring wasn't worn or hasn't synced."}
    return {**answer, **found}


def _starts(day: date, zone: tzinfo, at: time = time()) -> int:
    return int(datetime.combine(day, at, zone).timestamp())


def _per_day(amounts: dict[date, float], digits: int | None) -> dict[str, Any]:
    if not amounts:
        return {}
    if len(amounts) == 1:
        return {"total": round(next(iter(amounts.values())), digits)}
    most, least = max(amounts, key=amounts.get), min(amounts, key=amounts.get)
    return {
        "average_per_day": round(sum(amounts.values()) / len(amounts), digits),
        "highest": {"day": most.isoformat(), "value": round(amounts[most], digits)},
        "lowest": {"day": least.isoformat(), "value": round(amounts[least], digits)},
        "days_with_readings": len(amounts),
    }


def _totals(
    store: Store, wearable_id: int, metric: str, days: list[date], zone: tzinfo
) -> dict[str, Any]:
    amounts = {}
    for day in days:
        start, end = _starts(day, zone), _starts(day + timedelta(days=1), zone)
        # A day in a drawer isn't a day without steps.
        if store.has_any(wearable_id, (HEART_RATE, STEPS, metric), start, end):
            amounts[day] = store.total(wearable_id, metric, start, end)
    return _per_day(amounts, None)


def _sleep(store: Store, wearable_id: int, days: list[date], zone: tzinfo) -> dict[str, Any]:
    nights = {}
    for day in days:
        if night := longest_sleep(
            store.readings(wearable_id, SLEEP_STAGE, *night_window(day, zone))
        ):
            nights[day] = night
    found = _per_day({day: night.minutes_asleep / 60 for day, night in nights.items()}, 1)
    if len(nights) == 1:
        night = next(iter(nights.values()))
        for name, at in (("fell_asleep", night.fell_asleep), ("woke_up", night.woke_up)):
            found[name] = datetime.fromtimestamp(at, zone).strftime("%H:%M")
    return found


def _levels(
    store: Store, wearable_id: int, metric: str, days: list[date], zone: tzinfo
) -> dict[str, Any]:
    start, end = _starts(days[0], zone), _starts(days[-1] + timedelta(days=1), zone)
    values = [reading.value for reading in store.readings(wearable_id, metric, start, end)]
    if not values:
        return {}
    found: dict[str, Any] = {
        "average": round(sum(values) / len(values)),
        "lowest": min(values),
        "highest": max(values),
    }
    if metric == HEART_RATE:
        asleep = [
            reading.value
            for day in days
            for reading in store.readings(
                wearable_id, metric, _starts(day, zone), _starts(day, zone, NIGHT_ENDS)
            )
        ]
        if asleep:
            found["average_midnight_to_6_am"] = round(sum(asleep) / len(asleep))
    return found
