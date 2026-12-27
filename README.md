# Time Log Android

Time Log on Android, in Kotlin and Jetpack Compose. The web app ([live](https://time.narzangelo.com/) · [source](https://github.com/naarrzz/time-log)) runs hidden underneath and still does all the logging, syncing and translating; the app draws the screens from it and adds what a browser tab can't:

- **Its own screens:** Ngayon, Gaps, Stats and Settings, with smooth swipes, long press menus, time wheels, drag to reorder tiles, and the iPhone app's look.
- **Start a tile without opening the app:** from the widget, Quick Settings, or a long press on the app icon. The tap keeps its time and is saved to your account right away. With no internet it waits and goes in by itself later, in order.
- **Live notification:** the running tile with a ticking timer, its color, and Stop, also on the lock screen. On Android 16 it asks to be a Live Update (a chip in the status bar).
- **Home screen widget:** running tile and timer, today's biggest totals, and 4 tiles you'd likely start next. Made small, it's only the timer on the tile's color.
- **Quick Settings:** shows what's running. A tap opens your tiles over whatever is on screen.
- **Reminders:** a tile still running after 4 hours (with Stop), and gaps left today at 9 PM. Inexact alarms, so they can be a few minutes late.
- **Updates itself** (the version here on GitHub): tells you when a new TimeLog.apk is out and installs it in two taps.

Not on the Play Store yet.

## Download
<a href="https://github.com/naarrzz/time-log-android/releases/latest/download/TimeLog.apk"><img src="https://img.shields.io/badge/Download%20TimeLog.apk-0071E3?style=for-the-badge&logo=android&logoColor=white" alt="Download TimeLog.apk for Android"></a>

Latest release, Android 8.0 and up. It isn't from the Play Store, so Android will warn that it's from an unknown source. See [Put it on your phone](#put-it-on-your-phone-sideload) below.

## Screenshots
Made-up logs, on the Android 16 emulator.

<p>
<img src="docs/screenshots/app.png" width="200" alt="The app with Gym running">
<img src="docs/screenshots/menu.png" width="200" alt="Long press on a tile: Start, Kasabay or log it for earlier">
<img src="docs/screenshots/widget.png" width="200" alt="The home screen widget with a timer, today's totals and four tiles">
<img src="docs/screenshots/notification.png" width="200" alt="The running timer in the notification shade, with Stop">
<img src="docs/screenshots/picker.png" width="200" alt="The tiles opened from Quick Settings, over the home screen">
</p>

## How it talks to the web app
The page posts its state to `window.TimeLogAndroid.postMessage(json)`, the same JSON the iPhone app gets:

```
{ running: {id, name, color, start, logStart, sub} | null, tiles: [{id, name, color}], top: [ids], today: [{id, name, color, ms}], gaps: n, day }
```

Only pages on time.narzangelo.com get `TimeLogAndroid`. The last state is kept on the phone for the widget, notification, shortcuts, reminders and reboots.

The page writes the logs, with one exception: a **tap** made without opening the app (`Taps.kt`).
1. The tap goes in a queue with its time, and everything outside the app switches at once (`Show.kt`).
2. It's sent to `POST https://watch.narzangelo.com/tl/queue` with a token that can only do that. The page gives the token (`{phoneToken}`), it's kept encrypted with Android's Keystore, and signing out removes it along with the account's waiting taps.
3. With no internet, Android runs `SendTapsJob` once it's back. Sending twice is safe.
4. When the app opens, the page gets what's left through `timeLogAction('queue', taps)` and answers `{queueDone: [times]}`. Without an account this is how every tap gets in.

`{googleSignIn: true}` opens Android's account picker (`GoogleSignIn.kt`), since Google doesn't allow its sign-in inside a WebView. The page gets the ID token through `timeLogGoogle(token, error)`.

Other messages: `{ui: {bg, scheme}}` colors the bars, `{haptic}` is a small vibration, `{saveFile}` is the backup file. The app calls `timeLogBack()` for the Back button.

The site has two addresses, and on some networks one of them never answers. `Opening.kt` and `Relay.kt` get past that; `Cover.kt` shows the logo, or "Walang internet", meanwhile. The page opens from its saved copy, so `Fresh.kt` checks on every open that it's the newest and opens the new one when it isn't.

## The app's own screens
`NativeScreens.kt` puts them over the page, and `screens/` draws them. They never read or write logs themselves: the page is asked for everything, and its rules, saves and words are the only ones.

- `window.timeLogModel(view, args)` gives what's on a screen as JSON. All of it is read in `Models.kt`, leniently: a field that's missing or odd never breaks a screen.
- `window.timeLogDo(op, args)` does what a tap there does, and says what went wrong or what to ask first.
- The page says `{changed}` when something did, `{toast}` for its short messages, and `{ui: {web}}` when it has something of its own open. The screens step aside for login and setup. A sheet (sharing, restore, reset, delete account, watch pairing) lies over them instead: the app sends `over`, the page around the sheet turns see-through and `ui.over` is true. A page before 0.17.0 doesn't, and shows as a whole.

`Page.kt` holds what the page said last. A tap on a tile shows at once, before the page has answered.

**The way back:** a page without `timeLogNativeApi`, or a model that can't be read, shows the page itself, as in 0.4.1. So does a tablet or phone held sideways, for the page's two columns.

## How the page gets the iPhone app's look
For when the page shows. `PageLook.kt` adds the three files in `app/src/main/assets/look` to it as it opens, so the page itself has nothing Android-only for this:

- `look.css`: the font, the tab bar, the blur behind the clock.
- `look.js`: the tab icons and the long press menu, and the room the page leaves for the bars. The page says what's in the menu (`timeLogMenu`), as it does for the iPhone.
- `pick.js`: time wheels and a calendar for the page's time and date fields.

The page fills the whole screen. The app tells it how much the status and navigation bars cover (`--safe-top`, `--safe-bottom`, `--bar-bottom`), since not every WebView does. The page's questions ("Sure ka?") are `Ask.kt`.

The iPhone's own font and icons may only be used on Apple's devices. The font here is [Inter](https://rsms.me/inter/) (SIL Open Font License, in `app/src/main/assets/licenses`), and the icons are drawn for this app.

## Build
Needs JDK 17 and the Android SDK (platform 36, build-tools 36.0.0). On a Mac with Homebrew:

```
brew install openjdk@17
brew install --cask android-commandlinetools
sdkmanager --sdk_root=/opt/homebrew/share/android-commandlinetools "platforms;android-36" "build-tools;36.0.0"
echo "sdk.dir=/opt/homebrew/share/android-commandlinetools" > local.properties
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew testSiteDebugUnitTest lintSiteRelease assembleSiteRelease
```

The APK for GitHub Releases lands in `app/build/outputs/apk/site/release/app-site-release.apk`. The Google Play bundle is `bundlePlayRelease`: see [docs/play-store.md](docs/play-store.md).

A release has two files: the APK as **TimeLog.apk**, and **changes.json**, which the update popup reads for what's new. Add the new version to [changes.json](changes.json) first, in both languages; a test checks that it's there.

**Testing:** debug builds never touch the real site. They're a separate app that opens `http://localhost:8321/fake.html`, a copy of the page with a fake backend and made-up data. Run `devtools/dev_server.mjs` from the iPhone app's repo, then `adb reverse tcp:8321 tcp:8321`.

## Put it on your phone (sideload)
No computer, cable, USB debugging or Developer options needed. Everything happens on the phone:

1. On the phone, tap the [Download link](https://github.com/naarrzz/time-log-android/releases/latest/download/TimeLog.apk) above.
2. Open the downloaded file. Android asks to allow installs from that app (Chrome or Files): allow it once.
3. Install, open Time Log, allow notifications, and sign in.
4. Long-press the home screen > Widgets > Time Log to add the widget.

<p>
<img src="docs/sideload/1-download.png" width="180" alt="Choose where to download TimeLog.apk">
<img src="docs/sideload/2-downloaded.png" width="180" alt="File downloaded, tap Open">
<img src="docs/sideload/3-open-with.png" width="180" alt="Open with Package installer">
<img src="docs/sideload/4-install.png" width="180" alt="Do you want to install this app?">
</p>
<p>
<img src="docs/sideload/5-play-protect.png" width="180" alt="Google Play Protect: More details">
<img src="docs/sideload/6-install-without-scanning.png" width="180" alt="Install without scanning">
<img src="docs/sideload/7-installed.png" width="180" alt="App installed, tap Open">
<img src="docs/sideload/8-notifications.png" width="180" alt="Allow Time Log to send notifications">
</p>

**Updates:** every time you open the app it checks GitHub Releases, and if there's a newer TimeLog.apk it asks, with what's new: tap **Update**, then **Install**. The first time, Android asks to allow installs from Time Log. **Mamaya** closes it until you open the app again. **Check for updates** in Settings asks right away. (Before v0.5.2 it looked at most every 6 hours.) Your login and logs stay. Android never lets an app from outside the Play Store install itself silently, so those two taps are the minimum. Changes to the web app need no update at all, since the app loads the live site.

You can also download the newer APK yourself and install it over the old one. Either way, every build has to be signed with the same debug key (built on the same Mac), or Android refuses the update.

For developers only: with USB debugging on, `adb install -r app-site-release.apk` also works.
