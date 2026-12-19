"""Tests for the sums behind an assistant's answers."""

from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest
from conftest import add_wearable
from integration.lookup import look_up
from integration.store import Reading

ZONE = ZoneInfo("Australia/Sydney")
TODAY = date(2026, 1, 15)


def at(days_ago, hour):
    day = datetime(2026, 1, 15, tzinfo=ZONE) - timedelta(days=days_ago)
    return int(day.timestamp()) + hour * 3600


@pytest.fixture
def ask(store):
    ring = add_wearable(store).id

    def ask(readings, reading, period):
        store.add(ring, [Reading(*r) for r in readings])
        return look_up(store, ring, reading, period, TODAY, ZONE)

    return ask


def test_averages_leave_out_today_and_days_without_the_ring(ask):
    steps = [("steps", at(0, 9), 50), ("steps", at(1, 9), 4000), ("steps", at(2, 9), 8000)]
    worn_without_steps = [("heart_rate", at(3, 9), 60)]
    assert ask(steps + worn_without_steps, "steps", "last_7_days") == {
        "from": "2026-01-08",
        "to": "2026-01-14",
        "unit": "steps",
        "average_per_day": 4000,
        "highest": {"day": "2026-01-13", "value": 8000},
        "lowest": {"day": "2026-01-12", "value": 0},
        "days_with_readings": 3,
    }


def test_one_day_is_a_total(ask):
    assert (
        ask([("steps", at(0, 9), 50), ("steps", at(0, 10), 70)], "steps", "today")["total"] == 120
    )


def test_last_night_belongs_to_today(ask):
    night = [("sleep_stage", at(1, 23) + i * 60, 40) for i in range(450)]
    found = ask(night, "sleep", "today")
    assert (found["total"], found["fell_asleep"], found["woke_up"]) == (7.5, "23:00", "06:30")
    assert "result" in ask([], "sleep", "yesterday")


def test_heart_rate_has_a_separate_average_for_the_night(ask):
    readings = [("heart_rate", at(1, 2), 50), ("heart_rate", at(1, 12), 90)]
    found = ask(readings, "heart_rate", "yesterday")
    assert (found["average"], found["lowest"], found["highest"]) == (70, 50, 90)
    assert found["average_midnight_to_6_am"] == 50


def test_says_so_when_there_is_nothing(ask):
    assert "wasn't worn" in ask([], "blood_oxygen", "last_30_days")["result"]
