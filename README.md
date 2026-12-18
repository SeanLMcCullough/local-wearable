# Local Wearable

Own your wearable's data: a local-first Android app and Home Assistant integration.
No vendor app, no vendor cloud.

**Status:** early development. The Android app can pair, sync
and chart heart rate and steps, but is only lightly tested. The Home Assistant integration
is new.

- [Architecture](docs/architecture.md)
- [Ring protocol](docs/protocol.md)
- [Test bench](bench/README.md)

## Supported rings

| Ring | Advertised name | Firmware | Status |
|---|---|---|---|
| Anko smart ring, SKU 43721191 (Kmart, Target Australia) | `Anko43721191` | `00010056V114` | In development: steps, heart rate history and live blood oxygen work; sleep not yet confirmed |
| Other Anko smart ring SKUs | `Anko<SKU>` | | Untested, expected to work |
| Other rings that use the JRing app | Varies | | Untested, may share the protocol |

If you try another ring, please open an issue with its advertised name, its firmware
version and what worked. Leave out its MAC address.

## Home Assistant

Needs Home Assistant 2026.12 or newer, reachable over HTTPS.

1. Copy `custom_components/local_wearable` into your Home Assistant `custom_components`
   folder, or unzip `home-assistant-integration.zip` from a release into your configuration
   folder. Restart Home Assistant.
2. Go to Settings, Devices & services, Add integration, and add **Local Wearable**.
3. In your Home Assistant profile, under Security, create a long-lived access token.
4. In the app's Settings tab, enter your address and the token.

Each person does steps 3 and 4 with their own account, and gets their own ring device.
Everyone who can log in to your Home Assistant can see these sensors. Readings are stored in
`local_wearable.db`; deleting a ring's device deletes its readings and statistics.

## Development

Needs JDK 21, the Android SDK, [gitleaks](https://github.com/gitleaks/gitleaks) and the
[bench virtual environment](bench/README.md). Turn on the pre-push checks once per clone:

```sh
git config core.hooksPath .githooks
```

Run them by hand with `scripts/check.sh`.

### Releases

Download the APK from the repository's Releases page. To publish one, raise `appVersion` in
`android/app/build.gradle.kts`, commit, push, then run `scripts/release.sh`. It builds and
signs on your machine, using a key described by
`~/.android/local-wearable/signing.properties` (`storeFile`, `storePassword`, `keyAlias`).
Back that folder up: without the key, existing installs can't be updated.

To install a debug build on a phone with USB debugging on: `cd android && ./gradlew installDebug`

This is an independent project, not affiliated with Kmart, Target or the ring's
manufacturer. It is not a medical device.

## Credits

Protocol knowledge builds on [PulseLoop](https://github.com/saksham2001/PulseLoopIOS)
and [Smart-Ring-Protocol](https://github.com/saksham2001/Smart-Ring-Protocol) by
Saksham Bhutani. See [NOTICE](NOTICE).
