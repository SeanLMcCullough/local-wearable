<p align="center"><img src="docs/images/rings/silver-large-standing.png" width="160" alt="Silver smart ring"></p>

# Local Wearable

**A free, open source app for the Anko smart ring sold by Kmart and Target in Australia, and an alternative to the JRing app.** It shows your heart rate, sleep, steps and blood oxygen on your Android phone, with no account and no cloud. It can also share them with Health Connect and [Home Assistant](#use-a-smart-ring-with-home-assistant).

**[Download](https://github.com/SeanLMcCullough/local-wearable/releases/latest)** · [Install](#1-install-the-android-app) · [Compatible rings](#compatible-rings) · [Questions](#questions) · [Report a problem](#report-a-problem)

This is an unofficial, independent project, not made or endorsed by Kmart, Target, Anko or the makers of JRing.

> **This GitHub repository is the only official place to get the app.** It isn't on Google Play or F-Droid. See [official downloads](#official-downloads).

| Today | A closer look |
|---|---|
| <img src="docs/images/today.png" width="400" alt="Today tab in light and dark mode, with tiles for heart rate, steps, energy and blood oxygen"> | <img src="docs/images/today-open.png" width="400" alt="Today tab in light and dark mode, with a chart of sleep, heart rate and steps"> |
| **Trends** | **Exercise** |
| <img src="docs/images/trends.png" width="400" alt="History tab in light and dark mode, with a month of sleep lengths and sleep times"> | <img src="docs/images/exercise.png" width="400" alt="Summary of a run in light and dark mode, with heart rate and effort"> |
| **Detailed sleep recording** | **Ring settings** |
| <img src="docs/images/sleep-recording.png" width="400" alt="Sleep report in light and dark mode, with blood oxygen and heart rate through the night"> | <img src="docs/images/ring.png" width="400" alt="Ring settings in light and dark mode, with how often to read heart rate and a battery chart"> |

## What it does

- **Heart rate** around the clock, compared with your usual.
- **Sleep:** when you fell asleep and woke, light and deep sleep, and how regular your nights are.
- **Steps** and **energy used**.
- **Blood oxygen** on demand.
- **Exercise tracking** with heart rate every second, and how hard you worked.
- **Detailed sleep recording** of one night, with a report to keep or share as a PDF.
- **Trends** over a week, month or year, and a note when a night is unusual for you.
- **Readiness, Sleep and Activity scores,** experimental and off until turned on, each compared with your own usual range, with a 30-second morning check-in that helps them fit you.
- **Two rings at once,** to compare them, and a way to pause a ring while someone borrows it.
- **Notifications** for a low battery or a step goal, and a **home screen widget**.
- **Sharing** with Health Connect, Home Assistant, and any spreadsheet through CSV export.

It leaves out the ring's blood pressure and stress readings, because an inexpensive ring can't measure them reliably.

## Why use it

- **Your data stays with you.** It's stored on your phone, with no account, advertising or tracking.
- **You own it.** Back it up, export it as CSV, or move it to a new phone whenever you like.
- **No lock-in.** No vendor app, Google Play listing or subscription. If the maker's app disappears, your ring keeps working.
- **Free and open source.** Anyone can read the code and check these claims.

## Use a smart ring with Home Assistant

The included integration turns an inexpensive smart ring into a health sensor for [Home Assistant](https://www.home-assistant.io). Readings go straight from your phone to your own server.

- **Track** heart rate, steps, sleep, blood oxygen and battery, with long-term history and ready-made dashboards.
- **Automate** your morning, a sleep summary or a charging reminder with [blueprints](#blueprints).
- **Compare** your sleep with bedroom temperature, light or anything else Home Assistant records.
- **Share** with your household. Each person gets their own ring.

<img src="docs/images/home-assistant.png" width="640" alt="Home Assistant dashboard with heart rate, sleep, steps and energy from a smart ring">

## Set it up

You need a [compatible ring](#compatible-rings) and a phone with Android 12 or newer.

| Step | | Time |
|---|---|---|
| [Install the app](#1-install-the-android-app) and connect your ring | Required | 5 minutes |
| [Share with Health Connect](#2-share-with-health-connect), for Google Fit and other health apps | Optional | 2 minutes |
| [Connect Home Assistant](#3-connect-home-assistant) | Optional | 15 minutes |

The app shows the same steps as you go, and more under **Settings**, **Help**.

## 1. Install the Android app

1. On your phone, open the [latest release](https://github.com/SeanLMcCullough/local-wearable/releases/latest). Under **Assets**, tap the file ending in `.apk`, and download it if your browser asks.
2. Open the file. If Android says your browser can't install unknown apps, tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**. Google Play Protect may offer to scan the app first. Either choice works.
4. Close the ring's own app, because the ring only talks to one app at a time.
5. Open **Local Wearable** and follow the steps to connect your ring.

To update, install the newer `.apk` over the top. Your readings are kept. The app can tell you about new versions if you turn that on in **Settings**, **Updates**.

<img src="docs/images/welcome.png" width="400" alt="Welcome screen in light and dark mode, with steps to connect the ring">

### Official downloads

The only official downloads are on this repository's [Releases page](https://github.com/SeanLMcCullough/local-wearable/releases). The Home Assistant Marketplace installs the integration from here too.

The licence lets other people share copies, so you may find some elsewhere. This project doesn't check or support them.

To check a download, run `apksigner verify --print-certs` on it. Official releases have this SHA-256 certificate fingerprint:

```
42bc43b0cddb74df4e08162c6597149751fe8c89178e5a70e2fec801f9a5a83d
```

### If Android blocks the app as unverified

Google is starting to require Android developers to register with it. This project hasn't. The rule [reaches all apps worldwide in 2027](https://developer.android.com/developer-verification), so you may not need this yet.

1. Open your phone's **Settings**, **About phone**, and tap **Build number** seven times. This shows **Developer options**, often under **System**.
2. In **Developer options**, turn on **Apps from unverified developers**.
3. Restart the phone, then wait 24 hours.
4. Go back to the same setting and allow these apps, for seven days or indefinitely. Updates need it too.
5. Install the app. When Android warns you, tap **Install anyway**.

The wait protects people from scammers. If someone contacted you and asked you to change this setting, stop.

## 2. Share with Health Connect

Health Connect is Android's shared store for health data. It's built into Android 14 and newer. On older phones, install it from Google Play.

1. In the app, open **Settings**, **Health Connect**, and tap **Connect**.
2. Choose what to share: heart rate, steps, blood oxygen, sleep and exercise.
3. Turn on Health Connect in the other app, such as Google Fit.

Sharing is one way. Local Wearable never reads your other health data. If your phone counts steps too, **Help** explains how to avoid counting them twice.

## 3. Connect Home Assistant

You need Home Assistant 2026.12 or newer, with an address that starts with `https://`.

1. **Install the integration**, then restart Home Assistant. [Open it in the Marketplace](https://my.home-assistant.io/redirect/marketplace_repository/?owner=SeanLMcCullough&repository=local-wearable&category=integration) (formerly HACS) and install it. If the link doesn't work, go to **Settings**, **Marketplace**, **Add from link**, and enter `https://github.com/SeanLMcCullough/local-wearable`.
2. **Add it** under **Settings**, **Devices & services**, **Add integration**, **Local Wearable**.
3. **Create a token.** Click your name at the bottom left, open **Security**, and create one under **Long-lived access tokens**. Copy it straight away, because it's shown only once.
4. **Connect the app.** On your phone, open **Settings**, **Home Assistant**, enter your address and token, and tap **Connect**.
5. **Add a dashboard** under **Settings**, **Dashboards**, **Add dashboard**. Choose **Local Wearable** for each person's own ring, or **Local Wearable household** for everyone.

To install it by hand, unzip `home-assistant-integration.zip` from the [latest release](https://github.com/SeanLMcCullough/local-wearable/releases/latest) into your Home Assistant configuration folder.

**Good to know**

- Each person repeats steps 3 and 4 with their own Home Assistant account.
- Everyone who can log in to your Home Assistant can see these sensors.
- The token can do anything your account can, so an account without administrator rights is safest. The app stores it encrypted.
- A conversation assistant can look up averages and totals, but only for sensors you expose to it under **Settings**, **Voice assistants**.
- To delete the data, delete the ring's device.

### Blueprints

Ready-made automations. Import one, then choose whose ring it's for.

| Blueprint | What it does | |
|---|---|---|
| When someone gets up | Runs your own actions once each morning, such as opening the blinds | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fgetting_up.yaml) |
| Send last night's sleep | Sends how long someone slept to a phone each morning | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fsleep_summary.yaml) |
| Remind someone to charge their ring | Sends a reminder at a time you choose, if the battery is getting low | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fcharge_reminder.yaml) |

To build your own, use the **Asleep** sensor. It can take hours to notice that you fell asleep, so don't use it to turn the lights off.

## Compatible rings

<img src="docs/images/rings/silver-medium-lying.png" width="150" alt="Silver ring"> <img src="docs/images/rings/black-medium-lying.png" width="150" alt="Black ring"> <img src="docs/images/rings/rose-gold-medium-lying.png" width="150" alt="Rose gold ring">

The Anko smart ring, sold in Australia by Kmart and Target. Its Bluetooth name is `Anko` followed by the Kmart code.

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

### Other rings that use JRing

Similar rings are sold under many names for the same JRing app, and some share the Anko ring's protocol. They may work, but this app is built for the Anko ring.

| Ring | What is known |
|---|---|
| Unbranded, appears in Bluetooth as `SMART_RING` | [Documented](https://github.com/saksham2001/Smart-Ring-Protocol) with the same protocol |
| SR08, also sold under other brands | [Listed](https://saksham2001.github.io/PulseLoopiOS/hardware/jring/) with the same protocol |
| TGR008, R18 | Have JRing manuals |
| R1, VL | Named on JRing's app page |

**Go by the app, not the model name.** Model numbers such as R06, R12 and SR16 are reused for different electronics. A ring made for QRing, SmartHealth, Da Rings, LuckRing or RWfit almost certainly won't work.

The app lists rings with the same maker ID by itself. If yours isn't there, turn on **Show other Bluetooth devices**. Then [tell us how it went](https://github.com/SeanLMcCullough/local-wearable/issues/new?template=ring.yml).

## Questions

**Can I use the Kmart or Target Anko ring without the JRing app?**

Yes. Local Wearable connects to the ring by itself.

**Can I keep using JRing as well?**

It's best not to. The ring talks to one app at a time, and JRing can change how often it measures.

**Is this the official Anko, Kmart or Target app?**

No, and those companies can't help you with it.

**Is there an iPhone version?**

No.

**Does it need the internet?**

Only to download it. The phone and ring talk over Bluetooth.

**What does "free and open source" mean for me?**

You can use, share and change the app at no cost. In return, it comes as it is. There is no official support, and no guarantee that it works, is accurate, or will be kept up to date. You use it at your own risk. [Reported problems](#report-a-problem) are looked at when someone has time.

**How accurate is it?**

It shows what the ring measures, and inexpensive rings are rough. Use it to follow your own trends. It isn't a medical device and can't diagnose anything, including sleep apnoea, so see a doctor if something worries you.

## Report a problem

1. Check **Settings**, **Help** in the app, and the [existing issues](https://github.com/SeanLMcCullough/local-wearable/issues?q=is%3Aissue).
2. In the app, open **Settings**, **Help**, and tap **Share debug log**. Save the file.
3. [Open an issue](https://github.com/SeanLMcCullough/local-wearable/issues/new?template=problem.yml) and attach the log. You need a free GitHub account.

Issues are public. The log leaves out your readings and hides the ring's address and your token, but check your screenshots for health data.

Found a security problem? [Report it privately](https://github.com/SeanLMcCullough/local-wearable/security/advisories/new).

## Development

[Architecture](docs/architecture.md) · [Ring protocol](docs/protocol.md) · [Detailed sleep recording](docs/sleep-recording.md) · [Local AI](docs/local-ai.md) · [Test bench](bench/README.md) · [Roadmap](docs/roadmap.md) · [Security](SECURITY.md)

Needs JDK 21, the Android SDK, [gitleaks](https://github.com/gitleaks/gitleaks) and the [bench virtual environment](bench/README.md). Turn on the pre-push checks once per clone, or run them with `scripts/check.sh`:

```sh
git config core.hooksPath .githooks
```

To install a debug build on a phone with USB debugging on: `cd android && ./gradlew installDebug`

[docs/images/rings](docs/images/rings) has transparent pictures of the ring in every colour, size and pose, drawn by `scripts/export-ring-images.sh`.

## Credits

Protocol knowledge builds on [PulseLoop](https://github.com/saksham2001/PulseLoopIOS) and [Smart-Ring-Protocol](https://github.com/saksham2001/Smart-Ring-Protocol) by Saksham Bhutani. See [NOTICE](NOTICE).

Energy estimates use the Mifflin-St Jeor equation for resting energy, and Keytel et al. (2005) for exercise.

The insights start from published research, listed with its authors in [docs/sources.json](docs/sources.json) and on the app's Sources page. The authors don't endorse this app.

## Licence

Copyright 2026 Sean McCullough. Free to use, share and change under the [Apache License 2.0](LICENSE). [docs/protocol.md](docs/protocol.md) is under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

If you share your own version, keep the copyright notices, say what you changed, and please give it another name.

Anko, Kmart, Target, JRing and other names belong to their owners, and are used only to describe what the app works with.
