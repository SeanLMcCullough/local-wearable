"""Works out nights from the ring's sleep readings, in the same way as the app.

No Home Assistant imports, so it can be tested alone.
"""

from __future__ import annotations

from collections.abc import Iterable
from dataclasses import dataclass
from datetime import date, datetime, time, timedelta, tzinfo

from .store import Reading

MINUTE = 60
HOUR = 60 * MINUTE

AWAKE = 0

LONGEST_INTERRUPTION = HOUR
"""Being up for longer than this makes it two sleeps."""

REPORTED_WITHIN = HOUR
"""The ring has been seen reporting sleep up to 45 minutes late."""

STALE_AFTER = 2 * HOUR
"""Without a sync for this long, nobody knows whether the wearer is asleep."""

STEPS_WHEN_UP = 50
"""More than a trip to the bathroom."""


@dataclass(frozen=True)
class Night:
    """One period of sleep. Times are UTC epoch seconds, and `woke_up` is exclusive."""

    fell_asleep: int
    woke_up: int
    minutes_asleep: int

    @property
    def minutes_awake(self) -> int:
        return (self.woke_up - self.fell_asleep) // MINUTE - self.minutes_asleep


def night_window(day: date, zone: tzinfo) -> tuple[int, int]:
    """A night belongs to the day it ends on. 6 pm keeps afternoon naps with their own day."""
    evening = time(18)
    start = datetime.combine(day - timedelta(days=1), evening, zone)
    return int(start.timestamp()), int(datetime.combine(day, evening, zone).timestamp())


def longest_sleep(readings: Iterable[Reading]) -> Night | None:
    """The longest sleep, so a nap doesn't stretch the night."""
    minutes = sorted({reading.at for reading in readings if reading.value != AWAKE})
    sleeps: list[list[int]] = []
    for at in minutes:
        if not sleeps or at - sleeps[-1][-1] > LONGEST_INTERRUPTION:
            sleeps.append([])
        sleeps[-1].append(at)
    if not sleeps:
        return None
    longest = max(sleeps, key=len)
    return Night(longest[0], longest[-1] + MINUTE, len(longest))


def is_over(night: Night, last_sync: int | None) -> bool:
    """Whether the ring would have reported more sleep by now."""
    return last_sync is not None and last_sync - night.woke_up >= REPORTED_WITHIN


def is_asleep(
    last_asleep: int | None, steps_since: int, last_sync: int | None, now: int
) -> bool | None:
    """Whether the wearer still seemed asleep at the last sync. None if nobody can tell.

    The ring confirms sleep late, so this is slow to notice both falling asleep and, without any
    steps, waking up.
    """
    if last_asleep is None or last_sync is None or now - last_sync > STALE_AFTER:
        return None
    return last_sync - last_asleep < REPORTED_WITHIN and steps_since < STEPS_WHEN_UP
