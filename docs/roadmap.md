# Roadmap

In rough order. Nothing here is promised.

## Next

- **Sleep:** confirm what the ring's stage codes mean, then share them with Health Connect and
  Home Assistant. Both already get the times asleep and awake.
- **Recordings on a real ring:** exercise tracking and detailed sleep recording are only tested with a
  simulated one. See [what needs testing](sleep-recording.md).

## Later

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
