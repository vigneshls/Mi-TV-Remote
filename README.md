# MI-Remote

**Ad-free Android phone remote for Mi TV 4X and Android TV.** Control the TV over Wi-Fi with a D-pad, volume
and voice search, and open Netflix, YouTube, Prime Video, Hotstar, JioTV, Sun NXT, ZEE5 and Sony LIV with one tap.

**Developed by Vigneshls** ([@vigneshls](https://github.com/vigneshls))

[Download the APK](../../releases) · [ADB setup guide](docs/ADB-SETUP.md) · [Troubleshooting](#troubleshooting)

---

## Why MI-Remote
- **No ads, no tracking, no sign-in.** You don't need a Xiaomi or Google account.
- **Works over your home Wi-Fi.** It doesn't need Bluetooth or infrared, so you don't have to point the phone at the TV.
- **Opens your apps with one tap,** including Indian regional apps that the TV's own remote can't reach directly.
- **Built and tested on the Mi TV 4X.** It also works with other Android TV and Google TV sets.

Current version: **1.4.1** · Android 8.0 or newer on the phone

---

## Features

### Remote control
| Area | Keys |
|---|---|
| Power and source | Power, Input, Settings |
| Navigation | D-pad (↑ ↓ ← →), OK, Back, Home, Menu |
| Volume | Volume + / −, Mute. The TV's current volume level is shown on screen |
| Playback | Play/Pause, Rewind, Fast forward |

The D-pad, volume and seek keys repeat while you hold them, and every key press gives a small vibration.

### One-tap app buttons
| Button | Opens |
|---|---|
| Netflix | Netflix for Android TV |
| YouTube | YouTube for Android TV |
| Prime Video | Amazon Prime Video |
| Hotstar | JioHotstar |
| JioTV | JioTV (any JioTV build installed on the TV) |
| Sun NXT | Sun NXT |
| ZEE5 | ZEE5 |
| Sony LIV | Sony LIV |

- **Smart app finding:** with ADB mode on, each button looks through the apps actually installed on your TV.
  If your TV has a different build of an app, MI-Remote still finds it by name.
- **Missing apps:** if an app isn't on the TV, MI-Remote offers to open its page in the TV's Play Store so you
  can install it, or lets you choose another app the TV has.
- **Check TV apps** (⋮ menu) lists which app each button opens, or which ones are missing.
- **Choose from TV apps** (⋮ > Edit app buttons) points any button at any app on your TV.
- **Rename buttons** and change their links any time.
- **Automatic second try:** if the TV refuses to open an app over the normal connection, MI-Remote retries
  with the app's website link.

### Voice search and typing
- Tap **Voice search** and speak. Your words are typed into the search box on the TV, then MI-Remote presses Enter.
- The **keyboard** button types any search you enter, and **⌫** deletes one letter on the TV.
- It works in YouTube and other apps that have a search box. English letters and numbers only.

### Connection and security
- **Finds your TV by itself** on the Wi-Fi network, or you can type the TV's IP address.
- **Pairs with the 6-character code** shown on the TV, the same method Google's own TV remote uses.
- **Pins the TV's certificate:** after pairing, every connection checks the TV's security certificate. If the TV
  is reset, MI-Remote asks you to pair again.
- **Reconnects by itself,** and follows the TV if the router gives it a new IP address.

---

## Download and install
1. Open the [Releases](../../releases) page and download **MI-Remote.apk** to your Android phone.
2. Open the file. When Android asks, allow your browser or file manager to **install unknown apps**.
3. Open **MI-Remote** from your app drawer.

## Pair with your TV
1. Turn the TV on, and connect the phone to the **same Wi-Fi network** as the TV.
2. In MI-Remote, tap your TV in the list. If it doesn't appear, type the TV's IP address, which you can find
   on the TV under **Settings > Network & Internet > your Wi-Fi network**.
3. A **6-character code** (0-9, A-F) appears on the TV. Type it into the phone and tap **Pair**.
4. The remote opens. After this first time, MI-Remote connects by itself.

Pairing needs no developer mode. The remote keys work straight away.

## Turn on ADB mode (needed for app buttons on the Mi TV 4X)
On the Mi TV 4X, the TV accepts key presses from the remote but refuses its "open app" command. ADB mode
opens apps directly. You only set it up once:

1. On the TV: **Settings > Device Preferences > About**. Select **Build** 7 times until it says *"You are now a developer"*.
2. **Settings > Device Preferences > Developer options**: turn on **USB debugging**. If you also see **Network debugging**
   or **ADB debugging**, turn that on too.
3. In MI-Remote: **⋮ > Open apps with ADB > Connect**.
4. The TV asks **"Allow USB debugging?"**. Tick **Always allow from this computer** and press **OK** with the TV's own remote.

The menu now shows **Open apps with ADB: On**. Full guide, safety notes and troubleshooting: **[docs/ADB-SETUP.md](docs/ADB-SETUP.md)**.

---

## Which TVs work
MI-Remote works with Xiaomi TVs and boxes that run **Android TV or Google TV**. You can tell yours does if it has
the Google Play Store and Google Assistant. These include:
- Mi TV 4X, Mi TV 4A Pro, Mi TV 5X and Mi TV P1
- Xiaomi TV A, A Pro and X series (Google TV)
- Mi Box S and Mi TV Stick
- Android TV and Google TV sets from other brands

These probably **won't** pair:
- Older 2018 Mi TVs that run PatchWall without Android TV, such as the first Mi LED TV 4A and Mi LED TV 4 models
- China-market Mi TVs
- Xiaomi TVs that run Fire OS (Fire TV Edition)

These TVs don't have Google's "Android TV Remote Service", which pairing needs.
**Quick test:** if your TV shows a 6-character code when you pair, MI-Remote works with it.

This list is based on which operating system each model ships with. Only the Mi TV 4X has been tested by
the developer. Reports from other models are welcome in [Issues](../../issues).

---

## Troubleshooting
| Problem | Fix |
|---|---|
| No TV in the list | Put the phone and TV on the same Wi-Fi (not a guest network), or type the TV's IP address. |
| No code appears on the TV | On the TV, open **Settings > Apps > See all apps > Show system apps > Android TV Remote Service**. Check that it's enabled, and update it from the Play Store. |
| "This phone isn't paired" after a TV reset | Pair again. The TV forgets remotes when it's reset. |
| An app button does nothing | Turn on **Open apps with ADB** (see above). |
| "The TV rejected the last command" / "The TV refused to open …" | The TV won't open that app over the normal connection. Turn on **Open apps with ADB**. |
| "… isn't on your TV" | Tap **Open in TV Play Store** to install it, or **Choose TV app** to pick the build your TV has. |
| Some apps don't open even with ADB on | Run **⋮ > Check TV apps** to see which apps the TV has. |
| ADB Connect fails, or no prompt on the TV | Check that USB debugging is on, restart the TV, and tap Connect again. See [docs/ADB-SETUP.md](docs/ADB-SETUP.md). |
| Voice search types nothing | Open the app's search screen on the TV first, then tap Voice search. |
| JioTV button | The TV version of JioTV is made mainly for Jio's own set-top boxes. If your TV has no JioTV app, use Choose TV app to point the button at another app. |

---

## Privacy
- MI-Remote shows no ads and has no analytics, crash reporting or tracking code.
- It only talks to your TV on your home network. It sends nothing to any server.
- **Voice search** uses your phone's built-in voice typing (usually Google). That service turns your speech into
  text under its own privacy policy, and it may process the audio online. If you don't use the mic button,
  no audio leaves your phone.
- Permissions: network access (to reach the TV), and Wi-Fi state and multicast (to find the TV).
  MI-Remote has no microphone permission, because the phone's voice-typing screen does the listening.

---

## Version history
| Version | Changes |
|---|---|
| 1.4.1 | Retries with the app's website when the TV refuses an app. Clearer message when the TV refuses a command. |
| 1.4.0 | Finds apps on the TV (Check TV apps, Choose from TV apps), offers Play Store install for missing apps, and opens apps more reliably over ADB. |
| 1.3.0 | Renamed MI-Remote. Added the About screen and the full ADB guide. |
| 1.2.0 | Voice search, keyboard and backspace. |
| 1.1.0 | Open apps with ADB, for TVs that refuse the remote's open-app command. |
| 1.0.0 | First release: pairing, remote keys and 8 app buttons. |

---

## Build from source
Requires JDK 17+ and the Android SDK (platform 35).
```
./gradlew testDebugUnitTest   # 33 tests, including a simulated TV over real TLS
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

### How it works
- `protocol/`: pure Kotlin with no Android dependencies.
  - The Android TV Remote protocol v2: pairing on port 6467 and control on port 6466, over TLS with the phone's
    own self-signed certificate.
  - ADB on port 5555, used to open apps and type text, through the [dadb](https://github.com/mobile-dev-inc/dadb) library.
- `RemoteViewModel.kt`, `ui/RemoteUi.kt`: Jetpack Compose UI.
- `TvDiscovery.kt`: Wi-Fi discovery (mDNS `_androidtvremote2._tcp`).

The message formats follow the schemas in the open-source [androidtvremote2](https://pypi.org/project/androidtvremote2/)
library. The tests check the encoder byte for byte against Google's protobuf library.

---

**MI-Remote is developed by Vigneshls.**

MI-Remote is an independent project. It isn't made or endorsed by Xiaomi, Google or any streaming service.
Mi, Xiaomi and the app names above are trademarks of their owners.
