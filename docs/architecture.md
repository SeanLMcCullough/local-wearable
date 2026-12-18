# Architecture

```
Ring --BLE--> Android app --HTTPS--> Home Assistant integration --> card, entities
                   |
                   +--> Health Connect
```

The phone is the source of truth. Home Assistant and Health Connect are optional
destinations; the app works without either.

## Components

| Path | Role | State |
|---|---|---|
| `bench/` | Python tool for exploring the protocol from a desktop | Exists |
| `android/protocol` | Pure Kotlin encoder/decoder, no Android dependencies | Exists |
| `android/app` | BLE sync, Room storage, Compose UI; later uploads and alerts | First version, not yet tried with a ring |
| `custom_components/local_wearable` | HA integration and dashboard card, installed by HACS | Planned |

## Decisions

**UTC everywhere, local only on screen.** The ring stores local wall-clock seconds.
Convert to UTC when decoding, using the offset sent in the last time sync, and store
that offset with the sync state. Storage, record IDs, uploads and Health Connect use
UTC; only the UI and "today" boundaries use the viewer's time zone. After a time zone
or daylight saving change, read history with the old offset before sending a new time
sync.

**Stable record IDs.** `ring + metric + UTC timestamp`, so retries are idempotent.

**Offline first.** Samples go to Room, then an outbox tracks what HA has acknowledged.

**Each person uses their own HA account.** The integration attributes data to the user
who authenticated the request, so there is no per-user setup.

**Backfill as statistics.** HA entities show the latest value. Late data is imported as
hourly recorder statistics so it lands at the right time.

**Short connections.** The ring logs by itself. The app connects every 15 to 30 minutes
to sync, and stays connected only for live measurements.

**Encrypted backup only.** Android backs the database up to the user's Google account, but
only when it can encrypt it so that Google can't read it, which needs a screen lock. Backups
are limited to 25 MB per app, so readings are stored as small numbers with a single index.
The debug log is not backed up.

**Dropped links are normal.** A sync saves whatever arrived and only counts as complete when
the ring's announced totals match. The next sync rereads every day since the last complete one.

**Shareable debug log.** The app keeps a rolling log of connections, syncs and crashes.
"Share debug log" exports it with phone details. Never log readings; ring addresses are
masked. Frames the app can't decode are logged raw.

**Honest health metrics.** Blood pressure is labelled an estimate and is not written to
Health Connect by default. "Blood sugar" is not shown: an optical ring can't measure it.
