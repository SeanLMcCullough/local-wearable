"""Checks against the frames shared with the Kotlin library."""

from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

from ringtool import protocol

PATH = Path(__file__).resolve().parents[2] / "docs" / "fixtures" / "frames.tsv"
LINES = [line for line in PATH.read_text("utf-8").splitlines() if not line.startswith("#")]
FRAMES = {name: bytes.fromhex(data) for name, data in (line.split("\t") for line in LINES)}


def local(hours: int) -> datetime:
    return datetime(2026, 1, 2, 3, 4, 5, tzinfo=timezone(timedelta(hours=hours)))


COMMANDS = {
    "tx_time_sync_plus10": protocol.time_sync(local(10)),
    "tx_time_sync_minus5": protocol.time_sync(local(-5)),
    "tx_auto_logging_5min": protocol.auto_logging(True, 5),
    "tx_step_history_day1": protocol.day_request(0x10, 1),
    "tx_heart_rate_history_day1": protocol.day_request(0x16, 1),
    "tx_measure_spo2": protocol.measure("spo2"),
    "tx_keep_alive": protocol.frame(0x3A),
}
KINDS = {
    "rx_activity": "activity",
    "rx_battery": "battery",
    "rx_status": "status",
    "rx_steps": "steps",
    "rx_sleep": "sleep",
    "rx_live_heart_rate": "heart_rate",
    "rx_live_heart_rate_warming_up": "heart_rate",
    "rx_heart_rate_header": "hr_header",
    "rx_heart_rate_segment": "hr_segment",
    "rx_heart_rate_block": "hr_block",
    "rx_heart_rate_block_empty": "hr_block",
    "rx_heart_rate_end": "hr_end",
    "rx_measurement": "measurement",
    "rx_measurement_warming_up": "measuring",
    "rx_measurement_complete": "measurement_done",
    "rx_steps_refused": "refused",
    "rx_heart_rate_refused": "refused",
    "rx_unknown": "unknown",
}


def test_every_fixture_is_covered():
    assert FRAMES.keys() == COMMANDS.keys() | KINDS.keys()


@pytest.mark.parametrize("name", COMMANDS)
def test_encode(name):
    assert COMMANDS[name] == FRAMES[name]


@pytest.mark.parametrize("name", KINDS)
def test_decode(name):
    assert protocol.decode(FRAMES[name], timedelta(hours=10))["kind"] == KINDS[name]


def test_empty_heart_rate_slots_have_no_reading():
    block = protocol.decode(FRAMES["rx_heart_rate_block_empty"], timedelta(hours=10))
    assert block["values"] == [0xFF] * 12
    assert protocol.heart_rate(block["values"]) is None
    assert protocol.heart_rate([0xFF, 70, 0, 72, 0xFF]) == 72
