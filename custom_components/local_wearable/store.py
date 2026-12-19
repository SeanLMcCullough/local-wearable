"""Storage for raw readings.

Plain SQLite with no Home Assistant imports. Blocking, so call it from the executor.
"""

from __future__ import annotations

import sqlite3
import threading
from collections.abc import Callable, Iterable
from dataclasses import dataclass
from pathlib import Path

HOUR = 3600
EVER = 1 << 62

SCHEMA = """
CREATE TABLE IF NOT EXISTS wearable (
    id INTEGER PRIMARY KEY,
    user_id TEXT NOT NULL,
    address TEXT NOT NULL,
    slug TEXT NOT NULL UNIQUE,
    owner TEXT NOT NULL,
    firmware TEXT,
    battery INTEGER,
    last_sync INTEGER,
    UNIQUE (user_id, address)
);
CREATE TABLE IF NOT EXISTS reading (
    wearable INTEGER NOT NULL REFERENCES wearable (id) ON DELETE CASCADE,
    metric TEXT NOT NULL,
    at INTEGER NOT NULL,
    value INTEGER NOT NULL,
    PRIMARY KEY (wearable, metric, at)
) WITHOUT ROWID;
"""


@dataclass(frozen=True)
class Wearable:
    """One person's ring."""

    id: int
    user_id: str
    address: str
    slug: str
    owner: str
    firmware: str | None
    battery: int | None
    last_sync: int | None


@dataclass(frozen=True)
class Reading:
    """One value. `at` is UTC epoch seconds."""

    metric: str
    at: int
    value: int


@dataclass(frozen=True)
class Hour:
    """Readings summed up over one UTC hour."""

    start: int
    mean: float
    low: int
    high: int
    total: int
    running_total: int


class Store:
    """Readings from every wearable."""

    def __init__(self, path: Path | str) -> None:
        self._lock = threading.Lock()
        self._db = sqlite3.connect(path, check_same_thread=False)
        self._db.row_factory = sqlite3.Row
        self._db.execute("PRAGMA journal_mode = WAL")
        self._db.execute("PRAGMA foreign_keys = ON")
        self._db.executescript(SCHEMA)

    def close(self) -> None:
        with self._lock:
            self._db.close()

    def wearables(self) -> list[Wearable]:
        with self._lock:
            return [Wearable(**row) for row in self._db.execute("SELECT * FROM wearable")]

    def save_wearable(
        self,
        user_id: str,
        address: str,
        owner: str,
        slugify: Callable[[str], str],
        firmware: str | None,
        battery: int | None,
        last_sync: int | None,
    ) -> Wearable:
        """Add or update a ring. Its slug never changes, because statistics are named by it."""
        with self._lock, self._db:
            self._db.execute(
                "INSERT INTO wearable (user_id, address, slug, owner) VALUES (?, ?, ?, ?) "
                "ON CONFLICT DO NOTHING",
                (user_id, address, self._free_slug(slugify(owner) or "wearable"), owner),
            )
            row = self._db.execute(
                "UPDATE wearable SET firmware = ?, battery = ?, last_sync = ? "
                "WHERE user_id = ? AND address = ? RETURNING *",
                (firmware, battery, last_sync, user_id, address),
            ).fetchone()
            return Wearable(**row)

    def _free_slug(self, wanted: str) -> str:
        taken = {row["slug"] for row in self._db.execute("SELECT slug FROM wearable")}
        slug, number = wanted, 2
        while slug in taken:
            slug, number = f"{wanted}_{number}", number + 1
        return slug

    def delete_wearable(self, wearable_id: int) -> None:
        with self._lock, self._db:
            self._db.execute("DELETE FROM wearable WHERE id = ?", (wearable_id,))

    def add(self, wearable_id: int, readings: Iterable[Reading]) -> dict[str, int]:
        """Save readings. Returns the earliest time that changed, for each metric that did."""
        changed: dict[str, int] = {}
        with self._lock, self._db:
            for reading in readings:
                cursor = self._db.execute(
                    "INSERT INTO reading VALUES (?, ?, ?, ?) ON CONFLICT DO UPDATE "
                    "SET value = excluded.value WHERE value != excluded.value",
                    (wearable_id, reading.metric, reading.at, reading.value),
                )
                if cursor.rowcount:
                    changed[reading.metric] = min(
                        reading.at, changed.get(reading.metric, reading.at)
                    )
        return changed

    def latest(self, wearable_id: int, metric: str) -> Reading | None:
        with self._lock:
            row = self._db.execute(
                "SELECT metric, at, value FROM reading WHERE wearable = ? AND metric = ? "
                "ORDER BY at DESC LIMIT 1",
                (wearable_id, metric),
            ).fetchone()
        return Reading(**row) if row else None

    def last_asleep(self, wearable_id: int) -> int | None:
        """The newest minute asleep. The ring marks being awake with 0."""
        with self._lock:
            return self._db.execute(
                "SELECT MAX(at) FROM reading "
                "WHERE wearable = ? AND metric = 'sleep_stage' AND value != 0",
                (wearable_id,),
            ).fetchone()[0]

    def readings(self, wearable_id: int, metric: str, since: int, until: int) -> list[Reading]:
        with self._lock:
            rows = self._db.execute(
                "SELECT metric, at, value FROM reading "
                "WHERE wearable = ? AND metric = ? AND at >= ? AND at < ? ORDER BY at",
                (wearable_id, metric, since, until),
            ).fetchall()
        return [Reading(**row) for row in rows]

    def total(self, wearable_id: int, metric: str, since: int, until: int = EVER) -> int:
        with self._lock:
            return self._db.execute(
                "SELECT COALESCE(SUM(value), 0) FROM reading "
                "WHERE wearable = ? AND metric = ? AND at >= ? AND at < ?",
                (wearable_id, metric, since, until),
            ).fetchone()[0]

    def has_any(
        self, wearable_id: int, metrics: Iterable[str], since: int, until: int = EVER
    ) -> bool:
        wanted = tuple(metrics)
        marks = ", ".join("?" * len(wanted))
        with self._lock:
            return bool(
                self._db.execute(
                    f"SELECT EXISTS (SELECT 1 FROM reading "
                    f"WHERE wearable = ? AND metric IN ({marks}) AND at >= ? AND at < ?)",
                    (wearable_id, *wanted, since, until),
                ).fetchone()[0]
            )

    def hours(
        self, wearable_id: int, metric: str, since: int, zero_if: str | None = None
    ) -> list[Hour]:
        """Every hour with readings, from the one containing `since`.

        With `zero_if`, hours that only have readings of that metric are included as zero: the
        ring was worn, but there was nothing to count.
        """
        first = since - since % HOUR
        with self._lock:
            running = self._db.execute(
                "SELECT COALESCE(SUM(value), 0) FROM reading "
                "WHERE wearable = ? AND metric = ? AND at < ?",
                (wearable_id, metric, first),
            ).fetchone()[0]
            rows = self._db.execute(
                "SELECT at - at % 3600 AS start, AVG(value) AS mean, MIN(value) AS low, "
                "MAX(value) AS high, SUM(value) AS total FROM ("
                "SELECT at, value FROM reading WHERE wearable = ? AND metric = ? AND at >= ? "
                "UNION ALL SELECT at, 0 FROM reading WHERE wearable = ? AND metric = ? AND at >= ?"
                ") GROUP BY start ORDER BY start",
                (wearable_id, metric, first, wearable_id, zero_if, first),
            ).fetchall()
        hours = []
        for row in rows:
            running += row["total"]
            hours.append(Hour(**row, running_total=running))
        return hours
