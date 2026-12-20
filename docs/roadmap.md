# Roadmap

In rough order. Nothing here is promised.

## Before 1.0

Only fixes until these are done. Tick one only after seeing it on a real ring and phone.

**Accuracy.** Each is close to a separate measurement, or the app says how far off it can be.

- [ ] Steps, against a counted 200
- [ ] Heart rate, against a pulse counted for 60 seconds, at rest and after a walk
- [ ] Times of falling asleep, getting up in the night and waking, against written notes
- [ ] Heart rate carries on until midnight at the new pace of every 6 minutes, and the ring follows 6 and 10. See the
  [daily limit](protocol.md)

**Recordings.** Both finish, and their "not yet tested" notes are removed.

- [ ] Exercise, for 20 minutes or more
- [ ] Detailed sleep recording, for a whole night. See [what needs testing](sleep-recording.md).

**Reliability**

- [ ] Two phones sync for several days without losing readings
- [x] Updating from an older version keeps every reading
- [x] A day's steps and sleep match in the app and Home Assistant
- [ ] A day's totals match in Health Connect
- [ ] The three Home Assistant blueprints import from the README and run

These need longer, and don't hold up 1.0, because the app waits for enough data or calls them rough: sleep
regularity (about a week), "unusual for you" (14 nights) and the battery estimate (several discharges).

## Later

- **Sleep stages:** the codes now match the ring maker's app, so decide whether to share light and deep with
  Health Connect and Home Assistant. Both already get the times asleep and awake.
- **Better battery forecast:** the app now estimates when to charge. Check it against several full
  discharges of a real ring, then suggest a time when little is missed, such as while the wearer usually
  sits still.
- **Compare with other factors:** room temperature, light, noise and so on, outside this project. Readings and
  sleep are already in Home Assistant's statistics.
- **Ask about your readings in the app:** perhaps an optional "Ask" screen. Home Assistant assistants can
  already look readings up. See the [spike](local-ai.md).

## Needs investigating

- **Ring as a remote control:** JRing can use the ring as a remote, and the ring offers the standard
  Bluetooth input service (HID). We don't know what it sends, which gesture sends it, or whether a command
  has to switch it on first, which would need approval under the ring safety rules. Android keeps that service to itself, so the app can't read
  it. It might work by pairing the ring as an input device, with Android passing on its key presses.
  First find out, without writing to that service, what happens when the ring is paired that way.
