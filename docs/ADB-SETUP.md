# Open apps with ADB: one-time setup

## Why this is needed
MI-Remote talks to the TV in two ways:

1. **The Android TV remote connection.** You set this up by pairing with the code on the TV. It handles
   the keys, volume and power. On the Mi TV 4X, the TV's remote service accepts key presses but ignores the
   "open app" command, so the app buttons do nothing.
2. **ADB (Android Debug Bridge).** This is Android's built-in developer connection. MI-Remote uses it only
   to open apps and to type text. It needs a one-time switch on the TV and your OK on the TV screen.

## Step 1: Turn on Developer options on the TV
1. On the TV, open **Settings** (the gear icon at the top right of the home screen).
2. Go to **Device Preferences > About**.
3. Scroll to **Build** and press OK on it **7 times**. The TV shows *"You are now a developer"*.

## Step 2: Turn on USB debugging
1. Go back to **Device Preferences**. You'll now see **Developer options**. Open it.
2. Turn on **USB debugging**.
3. If the list also has **Network debugging** or **ADB debugging**, turn that on too. On some Mi TV
   firmware it's separate from USB debugging and controls ADB over Wi-Fi.

Despite the name, USB debugging also lets ADB connect over Wi-Fi (port 5555) on Mi TVs. No cable is needed.

## Step 3: Connect from MI-Remote
1. Make sure MI-Remote is paired and shows **Connected**.
2. Open the menu (⋮) > **Open apps with ADB** > **Connect**.
3. Within a few seconds the TV shows **"Allow USB debugging?"** with your phone's key fingerprint.
4. Tick **Always allow from this computer**, then press **OK** with the TV's own remote.
5. MI-Remote says "ADB connected". The menu now shows **Open apps with ADB: On**.

Every app button now opens its app through ADB, and voice search and the keyboard type through ADB.

## Troubleshooting
| What you see | What to do |
|---|---|
| "Couldn't connect to the TV's ADB" and no prompt on the TV | Check that USB debugging (and Network debugging, if it's listed) is on. Restart the TV and try again. |
| The prompt appeared, but you pressed Cancel or it timed out | Tap **Connect** again and press **OK** on the TV within a minute. |
| It worked before, but now fails after a TV update | Developer options can switch off after an update. Turn USB debugging on again. |
| The TV keeps asking every time | Tick **Always allow from this computer** before pressing OK. |
| "That app isn't installed on the TV" | Install the app from the TV's Play Store, or set its package in **Edit app buttons**. |

To remove the phone's ADB access: **Developer options > Revoke USB debugging authorizations**,
or turn USB debugging off. MI-Remote's normal keys keep working without ADB.

## Is it safe?
- ADB only accepts connections from devices you approve on the TV screen. Each phone has its own key.
- While USB debugging is on, another device on your Wi-Fi can ask for access too. The TV shows the same
  prompt, so **only press OK right after you tap Connect in MI-Remote**.
- MI-Remote only runs two kinds of command over ADB. It opens apps
  (`monkey -p <package> -c android.intent.category.LEANBACK_LAUNCHER 1`) and types text (`input text`).
  It also lists installed apps (`pm list packages`) to find the right one.
- You can turn USB debugging off at any time. You'd then need to repeat Step 3 to use the app buttons again.

---
MI-Remote is developed by Vigneshls.
