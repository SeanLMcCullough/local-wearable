# Local Wearable

Read `docs/architecture.md` for design decisions and `docs/protocol.md` for the ring.

## Ring safety

- Write only to characteristic `33F3` in service `56FF`. Never write to service `FEF5`
  (firmware update; can brick the ring), HID, or Generic Access/Attribute.
- Send only opcodes in `WRITE_ALLOWLIST` (`bench/src/ringtool/protocol.py`) and the
  commands in `Command.kt`. Adding to either, or sending bind action `05` (unbond), needs
  explicit human approval.
- Try new commands from `bench/` first. Log unknown frames; never act on them.

## Privacy

- This repo is public, or about to be. Never commit names, household details, HA URLs, tokens,
  ring MAC addresses or real health data.
- Location coordinates must never be logged, uploaded or backed up. They may appear only in an export
  where the person ticked location.
- Debug logs shared from the app go in `logs/`, which is gitignored. Never commit them.
- `images/` holds product photos we have no rights to. It is gitignored: never commit, copy, trace
  or filter them. The app's ring is drawn from geometry in `ui/ring/`, without brand marks.
- Real captures stay in `docs/fixtures/private/`. Committed fixtures are synthetic, or
  anonymised with MAC `02:00:00:00:00:01` (also inside `0C` and `F6` frames) and
  approved by the person whose data it is.

## Conventions

- Store and transmit UTC. Convert ring timestamps at decode; use local time only for display.
- Mark protocol facts as confirmed only when seen on a real ring.

## Checks

`scripts/check.sh` runs everything, and runs before each push. GitHub Actions checks pull requests only.
Never skip the hook.

- Python: `ruff check . && ruff format --check .`, then `pytest bench/tests tests/home_assistant/test_store.py`
- Home Assistant: `scripts/test-home-assistant.sh` runs the integration on a throwaway server in Docker.
  Not in the hook; run it after changing `custom_components/`.
- `android/`: `./gradlew check` (`./gradlew ktlintFormat` to fix style)

`docs/fixtures/frames.tsv` is shared by both test suites. When adding a frame, cover it in both.
