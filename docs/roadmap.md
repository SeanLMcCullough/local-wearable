# Roadmap

In rough order. Nothing here is promised.

## Next

- **Sleep:** confirm what the ring's stage codes mean, then share sleep with Health Connect and
  Home Assistant.
- **Detailed sleep recording:** an 8 to 10 hour session with more frequent readings and a full report.
  Starts with tests on a real ring. See the [plan](sleep-recording.md).
- **Not worn is not zero:** work out when the ring was off from missing heart rate readings. Show those
  times as gaps, leave those days out of averages, and make Home Assistant's daily totals unknown
  instead of 0 when there is nothing to go on.

## Later

- **Sessions:** the same frequent readings for exercise or any set period, with a stop button. Shares its
  groundwork with detailed sleep recording.
- **Longer baseline:** learn what is usual over 28 days, and point out when several signs change together,
  such as a higher overnight heart rate with worse sleep. It can say "this is unusual for you". It must
  not say "you are getting sick". Needs about four weeks of data to test, and "not worn" first.
- **Sleep regularity and social jetlag:** how consistent sleep times are, and how far they move between work
  days and free days. Uses start and end times, which are more trustworthy than stages. Needs a week or
  two of nights, and a way to say which days are free.
- **Battery forecast:** when to charge so that little is missed, such as while the wearer usually sits still.
  The ring's level is coarse: it can read 100% for ten hours. Needs several full discharges first.
- **Home Assistant sleep sensor:** asleep or awake, for automations. The ring confirms sleep up to three
  hours after it starts, and later blocks can be 45 minutes late, so it suits "has been asleep" and
  morning routines, not turning lights off as someone nods off. A live version would need a session.
- **Compare with other factors:** room temperature, light, noise and so on, outside this project. Readings are
  already in Home Assistant's statistics. Sleep needs to join them.
- **Ask about your readings:** a function that lets a local assistant in Home Assistant look up averages
  and totals. Perhaps later an optional "Ask" screen in the app. See the [spike](local-ai.md).

## Needs investigating

- **Ring as a remote control:** the ring offers the standard Bluetooth input service (HID), but we don't know
  what it sends, or which gesture sends it. Android keeps that service to itself, so the app can't read
  it. It might work by pairing the ring as an input device, with Android passing on its key presses.
  First find out, without writing to that service, what happens when the ring is paired that way.
