"""Tests for the integration's storage, which needs no Home Assistant."""

import importlib.util
import sys
from pathlib import Path

import pytest

PATH = Path(__file__).resolve().parents[2] / "custom_components" / "local_wearable" / "store.py"
spec = importlib.util.spec_from_file_location("local_wearable_store", PATH)
store_module = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = store_module
spec.loader.exec_module(store_module)
Reading, Store = store_module.Reading, store_module.Store

HOUR = 1_800_000_000 - 1_800_000_000 % 3600


@pytest.fixture
def store(tmp_path):
    store = Store(tmp_path / "test.db")
    yield store
    store.close()


def add_wearable(store, user="user", address="02:00:00:00:00:01", owner="Alex"):
    return store.save_wearable(user, address, owner, str.lower, "V1", 75, HOUR)


def steps(at, value):
    return Reading("steps", at, value)


def test_slug_is_unique_and_survives_a_rename(store):
    first = add_wearable(store)
    second = add_wearable(store, user="other")
    assert (first.slug, second.slug) == ("alex", "alex_2")
    renamed = add_wearable(store, owner="Sam")
    assert (renamed.id, renamed.slug) == (first.id, "alex")


def test_reports_only_what_changed(store):
    ring = add_wearable(store).id
    assert store.add(ring, [steps(HOUR + 60, 5), steps(HOUR, 3)]) == {"steps": HOUR}
    assert store.add(ring, [steps(HOUR + 60, 5), steps(HOUR, 3)]) == {}
    assert store.add(ring, [steps(HOUR + 60, 6), steps(HOUR, 3)]) == {"steps": HOUR + 60}


def test_late_readings_change_later_running_totals(store):
    ring = add_wearable(store).id
    store.add(ring, [steps(HOUR, 10), steps(HOUR + 7200, 5)])
    assert [h.running_total for h in store.hours(ring, "steps", HOUR)] == [10, 15]
    store.add(ring, [steps(HOUR + 3700, 100)])
    hours = store.hours(ring, "steps", HOUR + 3700)
    assert [(h.start, h.total, h.running_total) for h in hours] == [
        (HOUR + 3600, 100, 110),
        (HOUR + 7200, 5, 115),
    ]


def test_hours_when_worn_without_steps_are_zero(store):
    ring = add_wearable(store).id
    store.add(ring, [steps(HOUR, 10), Reading("heart_rate", HOUR + 3700, 60)])
    assert [h.total for h in store.hours(ring, "steps", HOUR)] == [10]
    hours = store.hours(ring, "steps", HOUR, "heart_rate")
    assert [(h.start - HOUR, h.total, h.running_total) for h in hours] == [
        (0, 10, 10),
        (3600, 0, 10),
    ]


def test_knows_whether_there_is_anything_since(store):
    ring = add_wearable(store).id
    store.add(ring, [steps(HOUR, 10)])
    assert store.has_any(ring, ("heart_rate", "steps"), HOUR)
    assert not store.has_any(ring, ("heart_rate", "steps"), HOUR + 1)
    assert not store.has_any(ring, ("heart_rate",), HOUR)


def test_deleting_removes_only_that_wearable(store):
    first, second = add_wearable(store).id, add_wearable(store, user="other").id
    for ring in (first, second):
        store.add(ring, [steps(HOUR, 10)])
    store.delete_wearable(first)
    assert store.latest(first, "steps") is None
    assert store.latest(second, "steps") == steps(HOUR, 10)
