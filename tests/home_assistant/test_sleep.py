"""Tests for working out nights. The app has the same rules in Night.kt."""

from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

from integration.sleep import Night, is_asleep, longest_sleep, night_window
from integration.store import Reading

ADELAIDE = ZoneInfo("Australia/Adelaide")
DAY = date(2026, 1, 15)
MIDNIGHT = int(datetime(2026, 1, 15, tzinfo=ADELAIDE).timestamp())


def asleep(start, minutes, stage=0x28):
    return [Reading("sleep_stage", start + i * 60, stage) for i in range(minutes)]


def test_a_night_belongs_to_the_day_it_ends_on():
    start, end = night_window(DAY, ADELAIDE)
    assert (MIDNIGHT - start, end - MIDNIGHT) == (6 * 3600, 18 * 3600)
    clocks_go_back = night_window(date(2026, 4, 5), ADELAIDE)
    assert clocks_go_back[1] - clocks_go_back[0] == timedelta(hours=25).total_seconds()


def test_quarter_hours_the_ring_left_out_count_as_awake():
    readings = asleep(MIDNIGHT, 60) + asleep(MIDNIGHT + 75 * 60, 45, stage=0x63)
    night = longest_sleep(readings)
    assert night == Night(MIDNIGHT, MIDNIGHT + 7200, 105)
    assert night.minutes_awake == 15


def test_naps_and_lying_awake_do_not_count():
    night = asleep(MIDNIGHT - 600, 10, stage=0) + asleep(MIDNIGHT, 400)
    assert longest_sleep(night + asleep(MIDNIGHT + 36000, 30)) == longest_sleep(night)
    assert longest_sleep(night).minutes_asleep == 400
    assert longest_sleep(asleep(MIDNIGHT, 60, stage=0)) is None


def test_asleep_until_the_ring_would_have_said_more():
    assert is_asleep(1000, 0, 1000 + 1800, 1000 + 2000) is True
    assert is_asleep(1000, 80, 1000 + 1800, 1000 + 2000) is False
    assert is_asleep(1000, 0, 1000 + 3600, 1000 + 3700) is False


def test_nobody_can_tell_without_a_recent_sync():
    assert is_asleep(1000, 0, 1500, 1500 + 7201) is None
    assert is_asleep(None, 0, 1500, 1500) is None
    assert is_asleep(1000, 0, None, 1500) is None
