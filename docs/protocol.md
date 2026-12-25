# Ring protocol

Observed on `Anko43721191`, firmware `00010056V114`. Builds on PulseLoop by Saksham Bhutani (CC BY 4.0); see [NOTICE](../NOTICE).

## Discovery

The ring advertises as `Anko<SKU>` with services `FEF5` and `1812`. It does **not** advertise `56FF`, so match on the name. Manufacturer data (company ID `0x594A`) contains the MAC address, followed by what looks like the device and firmware IDs. It accepts one connection and advertises only intermittently; taking it out of its case restarts it.

**Other rings.** A ring documented as `SMART_RING` advertises the same company ID and `FEF5`, and has the same `56FF` service. So those two together identify the family better than a name or model number, which are reused for other chips. `FEF5` is the firmware update service of Dialog (now Renesas) chips. The maker's update server lists the Anko ring's chip as Dialog too, and `V114` as its newest firmware (December 2026), so no update fixes the limits below.

## GATT

| | UUID |
|---|---|
| Service | `000056ff-0000-1000-8000-00805f9b34fb` |
| Write (with response) | `000033f3-0000-1000-8000-00805f9b34fb` |
| Notify | `000033f4-0000-1000-8000-00805f9b34fb` |

Frames are 20 bytes: opcode, then zero-padded payload, little-endian. No checksum or authentication. Subscribing triggers a status burst: `20`, `0C`, `F6` x2, `03`, `13`, `0B`.

## Clock

Timestamps are **local wall-clock seconds**: UTC epoch plus UTC offset. Time sync sends the offset in whole hours; part-hour zones are untested.

## Commands

| Op | Direction | Meaning |
|---|---|---|
| `01` | write, echoed | Time sync: local epoch u32, offset hours |
| `02` | write | Profile: age (bit 7 = male), height cm, weight kg, 0 |
| `03` | notify | Activity: ts [1..4], steps [5..8], metres [9..12], kcal [13..16] |
| `0B` | notify | Battery percent [1] |
| `0C` | both | Status: version [1..2], MAC [3..8], cid [9..10], did [11..12], 7 unknown bytes |
| `10 dd` | both | Step history for day `dd` (0 = today, to 6): ts [1..4], 15 one-minute counts |
| `11` | notify | Sleep, sent with step history: ts [1..4], 15 stages (`00` awake, `28` light, `63` deep) |
| `13` | notify | Ring clock: ts [1..4], the rest zero. Confirmed on two rings, where it matched the phone to the second |
| `14` | both | Start live HR: ts [1..4], bpm [5], once a second |
| `15` | write | Stop live HR; ring replies `27` then `15` |
| `16 dd` | both | HR history: see below |
| `19` | write | Auto-logging: start h, m, end h, m, enabled, cadence minutes, 1 |
| `1A` | write | Step goal u32 |
| `20` | both | Capability bitmap |
| `21` | write | Locale, ASCII |
| `23 m` | write | Measure: `00` off, `01` BP, `02` SpO2, `03` sugar, `04` stress |
| `24` | notify | Result: HR, systolic, diastolic, SpO2, fatigue, stress, sugar, HRV ms; zeros = warming up |
| `28` | notify | Measurement complete |
| `33` | write | BP calibration: systolic u16, diastolic u16 |
| `3A` | write | Keepalive; the ring disconnects after about 20 s idle |
| `48` | write | App identifier, ASCII, up to 18 bytes |
| `4B` | both | Bind: action, state, 1. Action `05` unbonds: never send |
| `51` | notify | Probably live steps: a u32 that rises about twice a second while walking |
| `52` | notify | Unknown, seen once |
| `F6` | notify | Firmware info |

**Never send `0E`.** It isn't in our allowlist. PulseLoop reports that it covers factory reset, power off, restart and firmware update.

PulseLoop also reports history requests for temperature (`39`), blood oxygen (`40`), activities (`25`) and stress (`55`), on rings that list them in their `20` reply. Not tried on the Anko ring.

A refused request is answered with its opcode plus `0x80` (`90`, `96`).

**History framing.** `10` has no terminator; stop after 2 s of silence. `16` replies with:

| Frame | Contents |
|---|---|
| `16 F0` | Local midnight [2..5], number of segments u16 [6..7]. From 256, see below |
| `16 AA` | Segment number from 1 [2], ts [3..6], number of blocks [7], seen up to 106 |
| `16 A0` | ts [2..5], index u16 [6..7], 12 HR values [8..19] |
| `16 FF` | Sent alone, without a header, for a day with no readings. Not sent after readings |

A heart rate read is complete when every announced segment and block has arrived. Silence alone is not enough: a dropped link looks the same as the end of the data.

**At most 255 segments a day.** The ring counts the segments it sends in one byte, so with 256 or more it sends only the number left over, starting from midnight. Seen on two rings. On one, 281 were announced and 25 sent, and the same on every retry. The rest of that day can't be read with `16`.

**What makes a segment.** Every block starts on an even minute, and its 12 values probably cover 2 minutes. Blocks 2 minutes apart share a segment: one had 106. Longer gaps start a new one. Logging every 5 minutes gives gaps of 4 and 6, so every reading is its own segment, and the limit comes at about 10 pm. Every 6 minutes stays below the limit, and a real ring kept to it, averaging 6 minutes over a day. Every 2 minutes should too, as one long segment.

It isn't known whether the block count [7] wraps too. Wait for a second of silence before treating a day as read.

## Observations

Seen on a real ring, but from few samples:

- **Background heart rate.** With `19` set to 5 minutes, readings arrived 4 or 6 minutes apart, each as one segment with one block. The 12 values are almost always identical and would overlap the next reading if they were minutes, so treat a block as one reading.
- **Future blocks.** Step history for today ends with an all-zero block stamped 23:45 that evening. Drop blocks that start in the future.
- **Live measurements.** `23 02` (SpO2) and `23 04` (stress) both gave a result after about 20 s. Until then `24` arrives about once a second with every field zero, so blood oxygen is at best one value per 20 s, not a stream. Both had the same fields filled in: HR, blood pressure, SpO2 and fatigue. Stress, sugar and HRV stayed zero in both, so this ring may not support them. Fatigue was 5 every time.
- The last 7 bytes of `0C` change on every connection.
- **Measuring adds readings.** Measuring blood oxygen every 2 minutes made the ring log background heart rate every 2 minutes as well, while it was connected. Without a connection it went back to 4 or 6.
- **The pace can be changed by another app.** On a ring also used with JRing, readings were exactly 30 minutes apart for two hours, until this app set it again.
- **Recording and battery.** Live heart rate with blood oxygen every 2 minutes took the level from 99% to 58% in under 8 hours.
- **Sleep.** On two rings, sleep blocks first appeared about three hours into the night, all at once, then one for each quarter hour. Every block held a single stage, so the resolution is 15 minutes. Only `28` and `63` were seen, never `00`. Blocks were missing where the wearer got up, so treat a gap as awake. The ring maker's app, JRing, shows `28` as light and `63` as deep: one whole night matched it in every quarter hour. How true the stages are to real sleep is unknown, and heart rate did not differ between them.
- **Heart rate is noisy.** Readings five minutes apart often differ by 20 bpm or more at rest, in the raw frames. Some are about double their neighbours, which suggests beats counted twice. How often varies between wearers. Use medians, not single readings.
- **No charging signal.** The battery level rose across several connections while charging, with no new kinds of frame. It also stayed at 100% for ten hours of wear, so it is coarse.
- `01` and `19` are echoed back. Enabling auto-logging started a live HR reading.
