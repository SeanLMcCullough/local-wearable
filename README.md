<img src="docs/images/rings/silver-large-standing.png" width="180" align="right" alt="">

# Local Wearable

**A free, open source app for the Anko smart ring sold by Kmart and Target in Australia, and an alternative to
the JRing app.** It shows your heart rate, sleep, steps and blood oxygen on your Android phone, without an
account or a cloud. If you like, it also sends them to Health Connect and
[Home Assistant](#use-a-smart-ring-with-home-assistant).

This is an unofficial, independent project. It isn't made, endorsed or supported by Kmart, Target, Anko or
the makers of JRing. Those names are used only to say which rings it works with.

**[Download the latest version](https://github.com/SeanLMcCullough/local-wearable/releases/latest)** ·
[How to install](#1-install-the-android-app) · [Supported rings](#supported-rings) ·
[Questions](#questions)

> **This GitHub repository is the only official place to get the app.** It isn't on Google Play or F-Droid.
> Anything you find there, or in a copy of this repository, wasn't put there by this project. See
> [official downloads](#official-downloads).

<img src="docs/images/today.png" width="260" alt="Today tab with tiles for heart rate, steps, energy and blood oxygen, and an overview of last night"> <img src="docs/images/today-open.png" width="260" alt="Today tab with the heart rate tile open, showing a chart of sleep, heart rate and steps"> <img src="docs/images/day.png" width="260" alt="Day tab with charts of sleep and heart rate">

<img src="docs/images/trends.png" width="260" alt="Trends tab with a month of sleep lengths and sleep times"> <img src="docs/images/sleep-recording.png" width="260" alt="Report of a detailed sleep recording, with blood oxygen through the night"> <img src="docs/images/exercise.png" width="260" alt="Summary of a run, with heart rate and effort">

(Screenshots show made-up data.)

## What it does

**Every day**

- **Heart rate** around the clock, with your range for the day and how it compares with your usual.
- **Sleep:** when you fell asleep and woke, time awake, light and deep sleep, and how regular your nights are.
- **Steps,** with a goal if you want one.
- **Energy used,** estimated from your heart rate, steps and profile.
- **Blood oxygen,** whenever you ask for it.
- **Trends** over a week, month or year, and a plain overview that says when a night is unusual for you.

**When you want more detail**

- **Exercise tracking** for a walk, run, ride or workout: heart rate every second, with how hard you worked.
- **Detailed sleep recording** for one night: heart rate every second and regular blood oxygen, with a report you
  can share as a PDF. It isn't a medical test, and can't detect or rule out sleep apnoea.

**Works with**

- **Health Connect,** so apps such as Google Fit can show your readings.
- **Home Assistant,** with sensors, history, ready-made dashboards and automations.
- **Spreadsheets and other tools,** through CSV export.

There is also a home screen widget, and optional notifications for things like a low ring battery.

The app leaves out some things the ring offers, such as blood pressure and stress, because we can't show that
those numbers mean anything. Some features are new and lightly tested. The [roadmap](docs/roadmap.md) says
what is still to be checked before version 1.0.

## Why use it

- **Your data stays with you.** Readings are kept on your phone. There is no account, advertising or tracking,
  and no server of ours to send them to. They go elsewhere only if you connect Health Connect or Home
  Assistant, share a file, or have Android's own backup turned on.
- **You can leave, and take everything with you.** Export your readings as CSV whenever you like, and import them
  on a new phone. Google's backup includes them only when your phone can encrypt it so that Google can't
  read it.
- **No lock-in.** It doesn't need the ring maker's app, a Google Play listing or a subscription. If a company shuts
  down its app or servers, your ring keeps working with this one.
- **Free and open source.** Anyone can read the code, check these claims and build it themselves.

## Use a smart ring with Home Assistant

The included [Home Assistant](https://www.home-assistant.io) integration turns a low-cost smart ring into a
health sensor for your smart home. Your phone sends readings straight to your own server.

- **Track:** heart rate, steps, sleep, blood oxygen and ring battery become sensors with long-term history, filed
  at the time they were measured. Two dashboards show your own ring or the whole household.
- **Automate:** open the blinds once you are up, send yourself last night's sleep, or get a reminder to charge the
  ring. Three [blueprints](#blueprints) do these without writing anything.
- **Compare:** put your sleep next to bedroom temperature, light or anything else Home Assistant records.
- **Share with family:** each person has their own ring and device.

[Set it up](#3-connect-home-assistant) in about 15 minutes.

## What's involved

| | Needed? | Time |
|---|---|---|
| [Install the Android app](#1-install-the-android-app) and connect your ring | Yes | About 5 minutes |
| [Share with Health Connect](#2-share-with-health-connect), for Google Fit and other health apps | Optional | 2 minutes |
| [Connect Home Assistant](#3-connect-home-assistant), for dashboards and [blueprints](#blueprints) | Optional | About 15 minutes |

You need a [supported ring](#supported-rings) and a phone with Android 12 or newer. You don't need an account,
or the ring's own app.

You don't have to remember any of this. The app shows the same steps as you go, and more under
**Settings**, then **Help**.

## 1. Install the Android app

The app isn't on Google Play, so you download it here and Android asks a few extra questions. The
wording varies between phones.

1. On your phone, open the [latest release](https://github.com/SeanLMcCullough/local-wearable/releases/latest).
   Under **Assets**, tap the file ending in `.apk`. Your browser may warn that this type of file can be
   harmful. Choose to download it anyway.
2. Open the downloaded file. If Android says your browser isn't allowed to install unknown apps, tap
   **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**.
4. Google Play Protect may offer to scan the app, because it hasn't seen it before. Either choice works.
   Scanning sends a copy of the app to Google. To skip it, look for **More details**, then **Install
   without scanning**. There is no need to turn Play Protect off.
5. Open **Local Wearable** and follow the steps to connect your ring. Close the ring's own app first,
   because the ring can only talk to one app at a time.

   <img src="docs/images/welcome.png" width="260" alt="Welcome screen with a drawing of the ring and steps to connect it">

Afterwards you can turn **Allow from this source** off again. To update, install the newer `.apk` the same
way, over the top. Your readings are kept. The app can tell you about new versions if you turn that on in
**Settings**, then **Updates**.

### Official downloads

The only official downloads are on this repository's
[Releases page](https://github.com/SeanLMcCullough/local-wearable/releases). HACS gets the Home Assistant
integration from here too. The app isn't published on Google Play, F-Droid or any other store.

The licence allows other people to share or change the code, so copies may turn up elsewhere. They aren't checked
or supported by this project, and could have been changed. Android won't install a copy signed by someone
else as an update to the official app.

To check a download yourself, run `apksigner verify --print-certs` on it. Official releases are signed with this
SHA-256 certificate fingerprint:

```
42bc43b0cddb74df4e08162c6597149751fe8c89178e5a70e2fec801f9a5a83d
```

### If Android blocks the app as unverified

Google is starting to require Android developers to register with it. This project hasn't.
[Google's timeline](https://developer.android.com/developer-verification) began on 30 September 2026 with
certain app stores in Brazil, Indonesia, Singapore and Thailand, and reaches all apps worldwide in 2027.
Until then you can most likely skip this section.

Once it applies to you, Android needs a one-time setting that takes a day to switch on:

1. Open your phone's **Settings**, then **About phone**, and tap **Build number** seven times. This shows
   the **Developer options** menu, which is often under **System**.
2. In **Developer options**, open **Apps from unverified developers** and turn it on. Android checks that
   nobody is pressuring you to do this.
3. Restart the phone, then wait 24 hours.
4. Go back to the same setting and allow these apps, either for seven days or indefinitely. Updates need it
   too, so seven days means doing this step again for each one.
5. Install the app. Android still shows a warning. Tap **Install anyway**.

The wait is there to protect people from scammers who talk them into installing something. If anyone
contacted you and asked you to change this setting, stop. You can turn Developer options off again
afterwards. Google's [questions and answers](https://developer.android.com/developer-verification/guides/faq)
have the current rules.

### Nice extras

- **Home screen widget:** hold a finger on your home screen, tap **Widgets**, and search for Local Wearable.
- **Exercise tracking:** heart rate every second during a walk, run, ride or workout, with how hard you worked
  and the energy used. New, and not yet tested with a real ring.
- **Detailed sleep recording:** heart rate every second and regular blood oxygen for one night, with a report you
  can keep or share. New, and tested for one night so far. Keep your phone within about a metre.
- **Notifications:** for a low battery, a full one, your step goal, or a ring that hasn't synced. All are off
  until you turn them on in **Settings**, then **Notifications**.
- **Moving to a new phone:** export on the old one, connect your ring on the new one, then import the file, all
  in **Settings**, then **Export and import**.
- **Energy estimates:** add your profile in **Settings**, then **Profile**. It never leaves your phone, except
  in an encrypted Google backup.

## 2. Share with Health Connect

Health Connect is Android's shared store for health data. Local Wearable can copy your readings there, so
that apps such as Google Fit can show them. It is built into Android 14 and newer. On older phones, install
it from Google Play first.

1. In the app, open **Settings**, then **Health Connect**, and tap **Connect**.
2. Choose what to share: heart rate, steps, blood oxygen, sleep, and exercise you track.
3. Turn on Health Connect in the settings of the other app, such as Google Fit.

Sharing is one way: Local Wearable never reads your other health data. Energy estimates are never
shared. You can stop at any time on the same page. If your phone counts steps as well, the
app's Help explains how to avoid counting them twice.

## 3. Connect Home Assistant

Home Assistant is free software that runs your smart home on your own hardware. If you don't already use it, skip this part, because the app works fully without it.

You need Home Assistant 2026.12 or newer, with an address that starts with `https://`.

1. **Add the integration.** Do one of these, then restart Home Assistant:
   - **With [HACS](https://hacs.xyz)**, the community store:
     [open this repository in HACS](https://my.home-assistant.io/redirect/hacs_repository/?owner=SeanLMcCullough&repository=local-wearable&category=integration)
     and tap **Download**. If the link doesn't work, add
     `https://github.com/SeanLMcCullough/local-wearable` under **Custom repositories**, with type
     **Integration**.
   - **Without HACS:** download `home-assistant-integration.zip` from the
     [latest release](https://github.com/SeanLMcCullough/local-wearable/releases/latest) and unzip it into
     your Home Assistant configuration folder.
2. **Turn it on.** In Home Assistant, go to **Settings**, **Devices & services**, **Add integration**, and
   choose **Local Wearable**.
3. **Create a token**, which is a long password made for one app. Click your name at the bottom left, open
   **Security**, and create one under **Long-lived access tokens**. Copy it straight away, because it is shown
   only once.
4. **Connect the app.** On your phone, open **Settings**, then **Home Assistant**. Enter your address, paste the
   token, and tap **Connect**. The app has buttons that open the right pages for you.
5. **Add a dashboard.** In Home Assistant, go to **Settings**, **Dashboards**, **Add dashboard**. Choose **Local
   Wearable**, which shows each person their own ring, or **Local Wearable household**, which shows everyone
   side by side.

<img src="docs/images/home-assistant.png" width="640" alt="Home Assistant dashboard with current readings and charts of heart rate, steps and energy">

(Made-up data.) Good to know:

- **More than one person?** Each does steps 3 and 4 with their own Home Assistant account, and gets their own
  ring device.
- **Who can see it?** Everyone who can log in to your Home Assistant.
- **Asking an assistant:** if you use a conversation assistant in Home Assistant, such as a local one with
  Ollama, it can look up averages and totals for you. It sees only the sensors you expose under **Settings**,
  **Voice assistants**, **Expose**, and none are exposed until you do. If your assistant runs in a cloud,
  the answers go there too.
- **The token** can do anything your account can. A separate account without administrator rights is safest. The
  app keeps it encrypted on your phone.
- **Energy estimates** are sent only if you turn that on, on the same page of the app. Your profile never is.
- **To delete the data,** delete the ring's device. Readings are kept in `local_wearable.db`.

### Blueprints

Blueprints are ready-made automations. Tap **Import**, then create an automation from the blueprint and choose
whose ring it is for. They need version 0.22 or newer of the integration.

| Blueprint | What it does | |
|---|---|---|
| When someone gets up | Runs your own actions once each morning, such as opening the blinds | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fgetting_up.yaml) |
| Send last night's sleep | Sends how long someone slept to a phone each morning | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fsleep_summary.yaml) |
| Remind someone to charge their ring | Sends a reminder at a time you choose, if the battery is getting low | [Import](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FSeanLMcCullough%2Flocal-wearable%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Flocal_wearable%2Fcharge_reminder.yaml) |

To build your own, use the **Asleep** sensor. The ring can take hours to confirm that you fell asleep, so don't
use it to turn the lights off.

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
times are recorded, but light and deep sleep are the ring's own rough guess.

The ring's Bluetooth name is `Anko` followed by a product code, which the app uses to guess the
size and colour. The ring named `Anko43721191` was tested with firmware `00010056V114`.

### Other rings that use JRing

Similar low-cost rings are sold under many names for the same JRing app, and some share the Anko ring's protocol.
They may work, but **only the Anko ring has been tested**.

| Ring | What we know | Tested here |
|---|---|---|
| Anko | Sold by Kmart and Target in Australia | Yes |
| Unbranded, appears in Bluetooth as `SMART_RING` | [Documented](https://github.com/saksham2001/Smart-Ring-Protocol) with the same protocol and maker ID | No |
| SR08, also sold under other brands | Sold for the JRing app, and [listed](https://saksham2001.github.io/PulseLoopiOS/hardware/jring/) with the same protocol | No |
| TGR008, R18 | Have JRing manuals. Protocol not checked | No |
| R1, VL | Named on JRing's app page. Protocol not checked | No |

**Go by the app, not the model name.** The same model number, such as R06, R12 or SR16, can hide different electronics
made for another app. If the manual says QRing, SmartHealth, Da Rings, LuckRing or RWfit, the ring almost
certainly won't work here.

To try one, turn on **Show other Bluetooth devices** when choosing your ring. Then please
[open an issue](https://github.com/SeanLMcCullough/local-wearable/issues) with its advertised name, its firmware
version and what worked. Leave out its MAC address.

## Questions

**Can I use the Kmart or Target Anko ring without the JRing app?**
Yes. Local Wearable connects to the ring by itself, including the first time.

**Can I keep using JRing as well?**
It's best not to. The ring talks to one app at a time, and JRing can change how often it measures.

**Is this the official Anko, Kmart or Target app?**
No. It is an independent project, and those companies can't help you with it. For help,
[open an issue](https://github.com/SeanLMcCullough/local-wearable/issues) here.

**Is there an iPhone version?**
No, only Android 12 and newer.

**Does it need the internet?**
Only to download it. After that the phone and ring talk over Bluetooth. Checking for updates is optional.

**Does it cost anything?**
No. There are no paid features, advertisements or subscriptions.

**How accurate is it?**
It shows what the ring measures, and low-cost rings are rough. Use it to follow your own trends. It is not a
medical device, so see a doctor if something worries you.

## Development

- [Architecture](docs/architecture.md)
- [Roadmap](docs/roadmap.md)
- [Ring protocol](docs/protocol.md)
- [Test bench](bench/README.md)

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

## Credits

Protocol knowledge builds on [PulseLoop](https://github.com/saksham2001/PulseLoopIOS)
and [Smart-Ring-Protocol](https://github.com/saksham2001/Smart-Ring-Protocol) by
Saksham Bhutani. See [NOTICE](NOTICE).

Energy estimates use the Mifflin-St Jeor equation for resting energy and the equation from
Keytel et al. (2005) for exercise.

## Licence and names

Copyright 2026 Sean McCullough. Free to use, share and change under the [Apache License 2.0](LICENSE).
[docs/protocol.md](docs/protocol.md) is under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) instead.

If you share your own version, the licence asks you to keep the copyright notices and say what you changed. Please
also give it another name, so that nobody takes it for the official app.

Anko, Kmart, Target, JRing, Google Play, Home Assistant and other names belong to their owners. They are used
here only to describe what the app works with.
