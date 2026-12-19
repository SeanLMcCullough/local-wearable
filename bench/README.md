# ringtool

Desktop test bench for the ring. Needs Python 3.12+ and a Bluetooth LE adapter.

```sh
cd bench
python -m venv .venv
.venv/Scripts/activate        # Linux/macOS: source .venv/bin/activate
pip install -e .[dev]
```

| Command | Does |
|---|---|
| `ringtool status` | Battery, steps, firmware |
| `ringtool arm` | Set the clock and turn on background logging |
| `ringtool history --day 0` | Steps, sleep and heart rate for a day (0 is today) |
| `ringtool hr` | Live heart rate |
| `ringtool measure spo2` | One-off measurement (`bp`, `spo2`, `stress`) |
| `ringtool record mixed --minutes 10` | Record continuously (`hr`, `spo2`, `mixed`), then show how complete it was |

The ring accepts one connection and advertises only briefly. If it isn't found,
disconnect any phone app, then put the ring in its case and take it out again.
Copy `.env.example` to `.env` and set `RING_ADDRESS` to connect as soon as it appears.

Connecting is retried because the link often drops. If it keeps failing on Windows, look
for `BTHUSB` event 7 in the System log: it means the Bluetooth adapter itself is crashing.

Every session is recorded to `docs/fixtures/private/`, which is gitignored because
captures contain the ring's MAC address and health data.

Checks: `scripts/check.sh`
