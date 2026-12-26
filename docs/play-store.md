# Google Play: answers and steps

Drafted 2026-12-26 from what the code does and Google's pages that day. Check each answer against the form before sending it. Only the account owner can fill in and submit the forms.

## Two versions
| | GitHub (`site`) | Google Play (`play`) |
|---|---|---|
| App ID | com.narzalcaide.timelog | com.narzangelo.timelog |
| Updates | Its own Update button | Google Play |
| REQUEST_INSTALL_PACKAGES | yes | no ([not allowed for self-updates](https://support.google.com/googleplay/android-developer/answer/9888170?hl=en)) |
| Signed with | this Mac's debug key, like every version so far | the upload key; Google signs what people install |

**The app ID can never change after the first upload.** It's a different app to Android than the GitHub one, because Play can't update an app signed with another key. Both fit on one phone, so nobody has to delete the old one before their logs are safe:
- With an account: sign in. Everything is there.
- Without one: in the old app, Settings → Backup, save the file. In the new app, Settings → Restore, pick it, Idagdag lahat (Add all). Then remove the old app and its widget. Tested with a week of logs: 60 of 60 came over.

## Make the bundle
The upload key is outside the repo: `~/.android/timelog-upload.properties` (storeFile, storePassword, keyAlias, keyPassword) and the .jks file it names. Never commit either one, or put a password in a command or a chat. If it's ever lost, Google can [reset an upload key](https://support.google.com/googleplay/android-developer/answer/9842756?hl=en).

```
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew bundlePlayRelease
```
Result: `app/build/outputs/bundle/playRelease/app-play-release.aab`. Without the key it builds unsigned, and Play refuses it. Raise versionCode for every upload.

## Checked against the rules
- **Target API:** 36, what new apps need [since August 31, 2026](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en).
- **Foreground service: none.** The old one (`specialUse`) only held the running notification. Play would ask for a reason and a video, and could refuse it. Android draws the ticking timer by itself, so a normal ongoing notification does the same job. Since Android 14 people can swipe either kind away while the phone is unlocked. If the form asks: "This app doesn't use foreground services."
- **Notifications:** asked once, after setup or sign-in. The app works without them.
- **Alarms:** inexact, so no exact-alarm permission.
- **Permissions in the bundle:** INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, POST_PROMOTED_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED. None needs a declaration.
- **Web page inside an app:** Play refuses apps that only show someone else's site. The site is ours, and the app adds the widget, Quick Settings, shortcuts, live notification, reminders and saving taps offline. Say so in the review notes.

## Data safety
Collected: yes. Shared: no. Encrypted in transit: yes. Can ask for deletion: yes. Sold: no.

| Data | Collected | Why | Required |
|---|---|---|---|
| Email address | yes | Account management | no, works without an account |
| Name | only for an account made with Google on the web, or typed for Sharing | Account management, App functionality | no |
| User IDs | yes | Account management, App functionality | no |
| Other user-generated content (logs, tiles, goals, schedules) | yes, with an account | App functionality | no |
| Device or other IDs (a random ID per install, in each day's History) | yes, with an account | App functionality | no |

- Without an account nothing in this table leaves the phone, so everything is optional.
- Google Firebase and Cloudflare work for the app (service providers), which the form doesn't count as sharing. Sharing logs with a person you invite is something the user starts, which it doesn't count either.
- No ads, analytics or crash reporting SDK in the app.
- Android's own backup can include a guest's logs, in their own Google account. It leaves out the sign-in, the account's data and the tap token.
- Privacy policy: https://time.narzangelo.com/privacy.html
- Delete account: https://time.narzangelo.com/delete-account.html
- In the app: Settings → Account → Delete account

The two pages and the delete button must be live on the site before the first upload.

## Content rating
Category: utility, productivity or other. No violence, sex, drugs, gambling or bad language. No location sharing, no purchases. Users can share logs with one person they invite by link, so answer **yes** if it asks whether users can share information with each other; there is no public content and no chat with strangers.

## Other forms
- Ads: none. News, health, financial, government: no.
- Target age: 18 and over, same as Punla. (Younger ages bring the Families rules.)
- Category: Productivity.

## App access (for the reviewer)
> Time Log works without an account: tap "Try muna, no account", then Skip. Tap a tile to start a log, tap Stop to end it. To see the account features (sync, sharing, delete account), sign in with the test account given here.
> Widget: long-press the home screen → Widgets → Time Log. Quick Settings: edit the tiles and add Time Log. Taps there are saved without opening the app.
> The app shows our own website, time.narzangelo.com.

Make a separate test account for this, with made-up logs. Never a real one.

## Only the account owner can do
1. Say yes to the app ID and to creating the upload key.
2. Google Play developer account: $25 once, ID, address. One account covers this app and Punla.
3. At least 12 testers with Android phones, opted in 14 days in a row, for each app ([rule](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en)). The same people can test both. Google asks how they used the app and what was changed.
4. Upload the bundle, fill in the forms above, submit.
5. Try the app on a real phone (list below).
6. For Continue with Google in the Play version: an Android OAuth client in Google Cloud (project time-log-110526) for com.narzangelo.timelog with the SHA-1 of the key Play signs with (Play Console, after the first upload). Then set `GOOGLE` to true for `play` in `app/build.gradle.kts`. Until then the button stays hidden there. The GitHub version has its client ("Time Log Android").
7. The GitHub APK after Play is out: from 2027 Android blocks new installs from [developers Google hasn't verified](https://developer.android.com/developer-verification), so register its key too or retire it.

## Not tested yet
- A real phone. Everything was on the Android 16 emulator, with made-up data.
- Android 8 to 15.
- The Live Update on Android 16 (the chip in the status bar): the emulator's version doesn't allow it, so only the normal notification was seen.
- Phones that close apps in the background (Oppo, Vivo, Xiaomi, Realme): the notification should stay, since it no longer needs the app running.
