# MI-Remote

Ad-free Android phone remote for Mi TV 4X and Android TV: D-pad, volume and voice search over Wi-Fi, plus one-tap buttons for Netflix, YouTube, Prime Video, Hotstar, JioTV, Sun NXT, ZEE5 and Sony LIV via ADB.

**Developed by Vigneshls** ([@vigneshls](https://github.com/vigneshls))

MI-Remote turns your Android phone into a full remote for your Mi TV over home Wi-Fi. It has no ads,
no tracking and no sign-in, and you don't need a Xiaomi or Google account. It was built and tested for the
**Mi TV 4X** and works with other Xiaomi TVs and boxes that run Android TV (see [Which TVs work](#which-tvs-work)).

## What it does
- **Full remote:** power, D-pad and OK, Back, Home, Menu, Input, Settings, Volume +/-, Mute,
  Play/Pause, Rewind and Fast forward. The D-pad, volume and seek keys repeat while you hold them.
- **One-tap app buttons:** Netflix, YouTube, Prime Video, Hotstar, JioTV, Sony LIV, ZEE5 and Sun NXT.
  You can rename any button and change the app it opens.
- **Voice search:** speak into your phone and the words are typed into the search box on the TV,
  for example in YouTube. There's also a keyboard for typing searches.
- **Finds your TV by itself** on the Wi-Fi network, or you can enter the TV's IP address.
- **Secure pairing** with the 6-character code shown on the TV. After pairing, the app checks the
  TV's security certificate on every connection.
- Shows the TV's volume level, reconnects by itself, and follows the TV if its IP address changes.

## No ads, no tracking
- MI-Remote shows no ads and has no analytics, crash reporting or tracking code.
- It needs no account and no sign-in.
- The app only talks to your TV on your home network. It sends nothing to any server.
- One exception: **Voice search** uses your phone's built-in voice typing (usually Google). That service
  turns your speech into text under its own privacy policy, and it may send the audio online to do that.
  If you don't use the mic button, no audio leaves your phone.
- Android permissions used: network access (to reach the TV), Wi-Fi state and multicast (to find the TV).
  No microphone permission: the phone's voice-typing screen does the listening.

## Install
1. Download **MI-Remote.apk** from the [Releases](../../releases) page and copy it to your phone.
2. Open it. When Android asks, allow your file manager or browser to install unknown apps.
3. The phone needs Android 8.0 or newer.

## Pair with your TV
1. Turn the TV on and keep the phone on the **same Wi-Fi** network as the TV.
2. Open **MI-Remote**. Tap your TV in the list, or type its IP address. You can find it on the TV
   under Settings > Network & Internet > your Wi-Fi network.
3. A 6-character code (0-9, A-F) appears on the TV. Type it in the app and tap **Pair**.
4. The remote opens. From then on, the app connects by itself.

Pairing needs no developer mode. It uses the same connection as Google's own TV remote.

## Open apps with ADB (needed on the Mi TV 4X)
On the Mi TV 4X and some other Mi TVs, the remote's keys work right after pairing, but the TV ignores the
"open app" command. **Open apps with ADB** fixes this, and you only set it up once.
Full steps with troubleshooting: **[docs/ADB-SETUP.md](docs/ADB-SETUP.md)**.

Short version:
1. On the TV: **Settings > Device Preferences > About**. Select **Build** 7 times until it says
   "You are now a developer".
2. **Settings > Device Preferences > Developer options**: turn on **USB debugging**. If you also see
   **Network debugging** or **ADB debugging**, turn that on too.
3. In MI-Remote: menu (⋮) > **Open apps with ADB** > **Connect**.
4. The TV asks **"Allow USB debugging?"**. Tick **Always allow from this computer** and press **OK**
   with the TV's own remote.

After that, every app button opens its app directly, and voice search types over ADB too.

## Voice search
1. On the TV, open the app's search screen (for example YouTube > Search).
2. In MI-Remote, tap **Voice search** and speak. Your words are typed into the TV's search box, then the app presses Enter.
3. The keyboard button types text you enter, and ⌫ deletes one letter on the TV.

Voice search and typing work with English letters and numbers. Tamil and other scripts can't be typed into the TV this way.

## Which TVs work
MI-Remote works with Xiaomi TVs and boxes that run **Android TV or Google TV**. You can tell yours does
if it has a Google Play Store and Google Assistant. These include:
- Mi TV 4X, Mi TV 4A Pro, Mi TV 5X and Mi TV P1
- Xiaomi TV A, A Pro and X series (Google TV)
- Mi Box S and Mi TV Stick
- Other brands' Android TV and Google TV sets work too.

These probably **won't** pair:
- Older Mi TVs from 2018 that run PatchWall without Android TV, such as the first Mi LED TV 4A and Mi LED TV 4 models
- China-market Mi TVs
- Xiaomi TVs that run Fire OS (Fire TV Edition)

These TVs don't have Google's "Android TV Remote Service", which pairing needs.
**Quick test:** if your TV shows a 6-character code when you pair, MI-Remote works with it.

This list is based on which operating system each model ships with. Only the Mi TV 4X has been tested
by the developer so far. Reports from other models are welcome.

## App buttons
| Button | Normal mode sends | ADB mode opens |
|---|---|---|
| Netflix | `https://www.netflix.com/title` | `com.netflix.ninja` |
| YouTube | `https://www.youtube.com` | `com.google.android.youtube.tv` |
| Prime Video | `https://app.primevideo.com` | `com.amazon.amazonvideo.livingroom` |
| Hotstar | `in.startv.hotstar` | `in.startv.hotstar` |
| JioTV | `com.jio.media.jiotvplus` | `com.jio.media.jiotvplus` (or any installed JioTV app) |
| Sony LIV | `com.sonyliv` | `com.sonyliv` |
| ZEE5 | `com.graymatrix.did` | `com.graymatrix.did` |
| Sun NXT | `com.suntv.sunnxt` | `com.suntv.sunnxt` |

In ADB mode, if the exact package isn't on your TV, MI-Remote looks for an installed app with a matching
name. If it finds none, it offers to open the app's page in the **TV's Play Store** so you can install it,
or lets you **choose any app installed on the TV** for that button.

- Menu > **Check TV apps** lists which app each button will open, or that it's missing.
- Menu > **Edit app buttons** > **Choose from TV apps…** points a button at any app on the TV.

Regional apps (JioTV, Sony LIV, ZEE5, Sun NXT) aren't always installed on a Mi TV, and some TVs have a
different build of them. Check TV apps shows which ones your TV has.

## Troubleshooting
- **No TV in the list:** check that the phone and TV are on the same Wi-Fi (not a guest network), then enter the TV's IP address yourself.
- **No code appears on the TV:** on the TV, open Settings > Apps > See all apps > Show system apps >
  **Android TV Remote Service**, and check that it's enabled and up to date in the Play Store.
- **"This phone isn't paired" after a TV reset:** pair again. The TV forgets remotes when it's reset or that service's storage is cleared.
- **An app button does nothing:** turn on [Open apps with ADB](docs/ADB-SETUP.md).
- **An app button says the app isn't on your TV:** tap **Open in TV Play Store** and install it with the TV remote,
  or tap **Choose TV app** and pick the app your TV has (for example a different JioTV build).
- **"The TV refused to open …":** the TV's remote service won't open that app from the normal connection
  (the Mi TV 4X refuses package links). MI-Remote then tries the app's website link automatically; if the
  TV refuses that too, turn on [Open apps with ADB](docs/ADB-SETUP.md).
- **JioTV:** the JioTV app for TVs is mainly for JioFiber/AirFiber set-top boxes. If your TV has no JioTV
  app at all, the button can't open it. Point the button at another app with Choose from TV apps.

## Build from source
Requires JDK 17+ and the Android SDK (platform 35).
```
./gradlew testDebugUnitTest   # 33 tests, including a simulated TV over real TLS
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

### Code layout
- `app/src/main/java/.../protocol/`: pure Kotlin with no Android dependencies.
  - The protobuf wire format, pairing on port 6467 and the control connection on port 6466.
  - TLS with the phone's own self-signed certificate.
  - Opening apps and typing over ADB, through the [dadb](https://github.com/mobile-dev-inc/dadb) library.
- `RemoteViewModel.kt`, `ui/RemoteUi.kt`: Jetpack Compose UI.
- `TvDiscovery.kt`: Wi-Fi discovery (mDNS `_androidtvremote2._tcp`).

The message formats follow the schemas in the open-source
[androidtvremote2](https://pypi.org/project/androidtvremote2/) library. The tests check the encoder
byte for byte against output from Google's protobuf library.

---
**Developed by Vigneshls.**

MI-Remote is an independent project. It isn't made or endorsed by Xiaomi, Google or any streaming service.
Mi, Xiaomi and the app names above are trademarks of their owners.
