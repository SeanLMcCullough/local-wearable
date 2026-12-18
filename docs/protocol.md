# Ring protocol

Observed on `Anko43721191`, firmware `00010056V114`. Builds on PulseLoop by Saksham
Bhutani (CC BY 4.0); see [NOTICE](../NOTICE).

## Discovery

The ring advertises as `Anko<SKU>` with services `FEF5` and `1812`. It does **not**
advertise `56FF`, so match on the name. Manufacturer data (company ID `0x594A`) contains
the MAC address, followed by what looks like the device and firmware IDs. It accepts one
connection and advertises only intermittently; taking it out of its case restarts it.

## GATT

| | UUID |
|---|---|
| Service | `000056ff-0000-1000-8000-00805f9b34fb` |
| Write (with response) | `000033f3-0000-1000-8000-00805f9b34fb` |
| Notify | `000033f4-0000-1000-8000-00805f9b34fb` |

Frames are 20 bytes: opcode, then zero-padded payload, little-endian. No checksum or
authentication. Subscribing triggers a status burst: `20`, `0C`, `F6` x2, `03`, `13`, `0B`.

## Clock

Timestamps are **local wall-clock seconds**: UTC epoch plus UTC offset. Time sync sends
the offset in whole hours; part-hour zones are untested.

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
| `13` | notify | Daily summary |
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
| `F6` | notify | Firmware info |

A refused request is answered with its opcode plus `0x80` (`90`, `96`).

**History framing.** `10` has no terminator; stop after 2 s of silence. `16` sends a `F0`
header (segment count u16 [6]), `AA` segments, `A0` blocks (ts [2..5], index u16 [6..7],
12 one-minute HR values) and an `FF` end frame.

## Observed differences and open questions

Seen on a real ring, but from few samples:

- Step history for today ended with an all-zero block stamped 23:45 that evening. Drop
  blocks that start in the future.
- `16` ended without an `FF` frame, so also stop on silence. The `F0` count was 4 when two
  `AA`/`A0` pairs followed, so it may count frames rather than segments.
- The 12 values in an `A0` block were nearly constant. They may be repeated or
  interpolated rather than measured each minute; check against the logging cadence.
- The last 7 bytes of `0C` change on every connection.
- `01` and `19` are echoed back. Enabling auto-logging started a live HR reading.
