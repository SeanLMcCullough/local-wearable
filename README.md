<img src="docs/images/rings/silver-large-standing.png" width="180" align="right" alt="">

# Local Wearable

Own your wearable's data: a local-first Android app and Home Assistant integration.
No vendor app, no vendor cloud.

**Status:** early. It pairs, syncs in the background, charts heart rate, steps and estimated
energy, takes blood oxygen readings, shares with Health Connect and Home
Assistant, and exports everything as CSV. It can also keep an optional location history, which is off
by default and never leaves the phone except in an export you ask for. Sleep is recorded but not
shown yet.

<img src="docs/images/welcome.png" width="260" alt="Welcome screen with a drawing of the ring and steps to connect it"> <img src="docs/images/today.png" width="260" alt="Today tab with heart rate, steps and energy used"> <img src="docs/images/day.png" width="260" alt="Day tab with charts of steps and active energy">

(Screenshots show made-up data.)

## Install the app

Needs Android 12 or newer.

1. Download the `.apk` from the [latest release](https://github.com/SeanLMcCullough/local-wearable/releases/latest) on your phone.
2. Open it, and allow installing from your browser if asked.
3. Follow the steps in the app to connect your ring. Help is in the Settings tab.
4. For heart rate, steps and battery on your home screen, add the Local Wearable widget.

## More

- [Architecture](docs/architecture.md)
- [Roadmap](docs/roadmap.md)
- [Ring protocol](docs/protocol.md)
- [Test bench](bench/README.md)

## Supported rings

<img src="docs/images/rings/silver-medium-lying.png" width="150" alt="Silver ring"> <img src="docs/images/rings/black-medium-lying.png" width="150" alt="Black ring"> <img src="docs/images/rings/rose-gold-medium-lying.png" width="150" alt="Rose gold ring">

The Anko smart ring comes in three sizes and three colours, sold in Australia by Kmart and Target.

| Size | Colour | Kmart code | Target code |
|---|---|---|---|
| Small | Black | 43721184 | 72466667 |
| Medium | Black | 43721191 | 72466537 |
| Large | Black | 43721207 | 72466629 |
| Small | Silver | 43796274 | |
| Medium | Silver | 43796281 | |
| Large | Silver | 43796298 | |
| Small | Rose gold | 43796304 | |
| Medium | Gold | 43796311 | 73190301 |
| Large | Gold | 43796328 | 73190318 |

Small and medium rings are known to work. The large size is untested, but expected to work. Sleep
is not confirmed on any of them yet.

The ring's Bluetooth name is `Anko` followed by a product code, which the app uses to guess the
size and colour. The ring named `Anko43721191` was tested with firmware `00010056V114`.

Other rings that use the JRing app may share the protocol, but are untested. To try one, turn
on **Show other Bluetooth devices** when choosing your ring.

If you try another ring, please open an issue with its advertised name, its firmware
version and what worked. Leave out its MAC address.

## Home Assistant

Needs Home Assistant 2026.12 or newer, reachable over HTTPS.

1. Install the integration, then restart Home Assistant:
   - **With [HACS](https://hacs.xyz):** [open this repository in HACS](https://my.home-assistant.io/redirect/hacs_repository/?owner=SeanLMcCullough&repository=local-wearable&category=integration)
     and download it. Or add it by hand under Custom repositories, with type Integration.
   - **Without HACS:** unzip `home-assistant-integration.zip` from the latest release into your
     Home Assistant configuration folder.
2. Go to Settings, Devices & services, Add integration, and add **Local Wearable**.
3. In your Home Assistant profile, under Security, create a long-lived access token.
4. In the app, open Settings, then Home Assistant, and enter your address and the token.
5. For a ready-made dashboard, go to Settings, Dashboards, Add dashboard, and choose
   **Local Wearable**, which shows each person their own ring, or **Local Wearable household**,
   which shows everyone side by side.

<img src="docs/images/home-assistant.png" width="640" alt="Home Assistant dashboard with current readings and charts of heart rate and steps">

Energy estimates are sent only if you turn that on in the app, on the same page. Your profile is never
sent.

(Made-up data.) Each person does steps 3 and 4 with their own account, and gets their own ring device.
Everyone who can log in to your Home Assistant can see these sensors. Readings are stored in
`local_wearable.db`; deleting a ring's device deletes its readings and statistics.

## Development

Needs JDK 21, the Android SDK, [gitleaks](https://github.com/gitleaks/gitleaks) and the
[bench virtual environment](bench/README.md). Turn on the pre-push checks once per clone:

```sh
git config core.hooksPath .githooks
```

Run them by hand with `scripts/check.sh`.

### Ring pictures

[docs/images/rings](docs/images/rings) has transparent PNGs of the ring in every colour, size and
pose. `scripts/export-ring-images.sh` regenerates them, the app icon and the
Home Assistant logo from the app's own drawing code.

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

Energy estimates use the Mifflin-St Jeor equation for resting energy and the equation from
Keytel et al. (2005) for exercise.

## Licence

[Apache 2.0](LICENSE), except [docs/protocol.md](docs/protocol.md), which is
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
