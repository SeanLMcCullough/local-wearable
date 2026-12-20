# Architecture

```
Ring --BLE--> Android app --HTTPS--> Home Assistant integration --> card, entities
                   |
                   +--> Health Connect
```

The phone is the source of truth. Home Assistant and Health Connect are optional destinations; the app works without either.

## Components

| Path | Role |
|---|---|
| `android/app` | Bluetooth sync, storage, charts and sharing |
| `android/protocol` | Pure Kotlin encoder and decoder, with no Android dependencies |
| `custom_components/local_wearable` | Home Assistant integration and dashboards |
| `blueprints/` | Home Assistant automations |
| `bench/` | Python tool for exploring the protocol from a desktop |

## Decisions

**UTC everywhere, local only on screen.** The ring stores local wall-clock seconds. Convert to UTC when decoding, using the offset sent in the last time sync, and store that offset with the sync state. Storage, record IDs, uploads and Health Connect use UTC; only the UI and "today" boundaries use the viewer's time zone. After a time zone or daylight saving change, read history with the old offset before sending a new time sync.

**Stable record IDs.** `ring + metric + UTC timestamp`, so retries are idempotent.

**Offline first.** Readings go to Room, each with a flag for whether HA has confirmed it. The upload queue is simply the unconfirmed ones, so an outage only delays them.

**Health Connect is write-only.** Readings carry a second queue flag, like uploads. Record IDs are `metric-time`, so repeats replace instead of adding up. Android's permission screen is the only on-off switch. Removing a ring clears what the app wrote there and shares the rest again.

**Each person uses their own HA account.** The integration attributes data to the user who authenticated the request, so there is no per-user setup.

**Backfill as statistics.** HA entities show the latest value and have no state class, because HA would file late readings under the wrong hour. The integration keeps raw readings in its own SQLite file and imports hourly statistics (`local_wearable:<person>_<metric>`) from them. A late reading rewrites every later hour, which keeps running totals right.

**Dashboard as a strategy.** The dashboard is generated when opened, from standard cards and a `local_wearable/wearables` command that returns the signed-in person's rings, or everyone's for the household dashboard. This is a convenience, not privacy: HA lets any user read any sensor.

**Access token.** The long-lived token gives full access to the person's HA account. It is encrypted with AES-GCM using a key held in the Android Keystore, stored outside backups, masked in logs, sent only over HTTPS, and never sent on to a redirect. Connecting replaces it and disconnecting deletes it.

**Recordings hold the ring.** A foreground service keeps one connection open for a whole session, and every other use of the ring waits. Progress is saved every ten seconds, and Android restarts the service if it has to end it. Debug builds have a simulated ring for the address `02:00:00:00:00:01`, because emulators have no Bluetooth.

**Short connections.** The ring logs by itself. The app connects every 15 to 30 minutes to sync, and stays connected only for live measurements.

**Borrowed rings can't mix people up.** A ring keeps about a week of readings, whoever wore it. Pausing a ring stores when, and anything logged in that time is dropped at the next sync. A second ring worn for comparison has its own table, so its readings can't reach charts, exports, HA or Health Connect, and nothing from before it was added is kept.

**Encrypted backup only.** Android backs the database up to the user's Google account, but only when it can encrypt it so that Google can't read it, which needs a screen lock. Backups are limited to 25 MB per app, so readings are stored as small numbers with a single index. The debug log is not backed up.

**Dropped links are normal.** A sync saves whatever arrived and only counts as complete when the ring's announced totals match. The next sync rereads every day since the last complete one.

**Shareable debug log.** The app keeps a rolling log of connections, syncs and crashes. "Share debug log" exports it with phone details. Never log readings; ring addresses are masked. Frames the app can't decode are logged raw.

**Not worn is not zero.** The ring doesn't say whether it is worn, but it reads heart rate every few minutes when it is, so over 15 minutes without a reading means it was off. Totals for such times are missing, not 0, on the phone and in HA. Averages use days worn for at least 10 hours if there are any.

**Energy is estimated on the phone.** Resting energy comes from the profile. Active energy takes, for each minute, the higher of a step-based and a heart-rate-based estimate, because walking raises both. Heart rate counts only above 40% of heart rate reserve, and only for two readings in a row, and never while the ring says the person is asleep. Estimates are computed when shown, never stored on the phone. If the person turns it on, active energy goes to HA in quarter hours, which fit every time zone's midnight, and is sent again when readings arrive late or the profile changes. The profile itself is never sent.

**Location is opt-in and stays put.** One precise point per sync, at most every 10 minutes, using Android's own location service. Points live in a separate database in the no-backup folder and are deleted after 90 days by default. Only an export the person asks for may contain them: never upload, back up, share or log coordinates.

**Notifications only for what is reliable.** They are off by default and checked after each sync. The ring doesn't report charging, so a battery reaching 100% counts as charged. There is no alert for leaving the ring behind: connections often fail with the ring in the same room.

**Updates without a store.** Off by default. A daily request reads where GitHub's "latest release" page redirects to, which names the version. It sends no identifiers and a fixed user agent. The app never downloads or installs anything itself.

**Import never overwrites.** It reads the app's own export and adds only times that have no reading yet, from any ring, so repeating it or importing after a sync doesn't double anything.

**Only metrics the ring can measure.** Blood pressure, blood sugar and stress are left out, because the ring can only guess them.
