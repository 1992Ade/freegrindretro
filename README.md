<img src="docs/icon.png" width="96" align="right" alt="Free Grind Retro">

# Free Grind Retro: Grindr on old phones

**[Download](../../releases/latest)** · **AltStore / SideStore source**: `https://github.com/1992Ade/freegrindretro/releases/latest/download/altstore.json`

Native, unofficial Grindr client made to **keep old phones working**: the official app and the web-based clients (Free Grind, Open Grind) need recent systems. It also runs on recent phones.

| | Minimum | Made for | Status |
|---|---|---|---|
| **iPhone** | **iOS 12** | iPhone 5s, 6, 6 Plus (stuck on iOS 12), and later | ✅ Available (`.ipa`) |
| **Android** | **Android 5.0** | Phones from 2014 on, custom ROMs included | ✅ Available (`.apk`), more recent and less tried than the iPhone one |

On **iOS 12** the official app no longer installs, and Free Grind / Open Grind run in a WebView that iOS 12's old Safari engine cannot display. Free Grind Retro keeps their **features** with its own native interface instead, light on memory and smooth on a 5s. It installs with a jailbreak and AppSync Unified, TrollStore, or any sideloading tool. iOS 12 limits: see [Signing in](#signing-in-what-works-december-2026).

On **Android** the official app needs Android 8.0. The Android version uses the same core, with a native interface for Android 5.0 and later, one `.apk` per processor type plus a universal one. It has the same functions and the same look as the iPhone version.

It reuses the part that matters most, the network layer:

- **Core** (`core/`, Rust): Open Grind's [grindr.rs](https://git.opengrind.org/open-grind/grindr.rs) library (MIT), the one Open Grind itself runs on: sign-in, token refresh, request fingerprint, real-time WebSocket, signed media uploads. When Open Grind fixes the API, updating the `grindr` crate brings the fix here.
- **iPhone app** (`App/`, Objective-C, UIKit): written for iOS 12.
- **Android app** (`android/`, Kotlin, no Google code): the iPhone app's functions, colours and layout, written for Android 5.0.
- **Notifications companion for Android** (`android-fcm/`): a small optional app, see [Notifications](#notifications).

## Thank you

A big thank you to the developers of **[Open Grind](https://git.opengrind.org/open-grind/open-grind)** and **[Free Grind](https://github.com/imaoreo/free-grind)** (imaoreo). They did the hard part: understanding how Grindr works, documenting it and sharing their code. Without them, this app would not exist. If you like it, support their projects first.

## Maintenance

I update Free Grind Retro **from time to time**, following Open Grind's progress. There is no schedule and no promise.

Ideally, the Open Grind or Free Grind teams would maintain a light version for old phones themselves: they know the subject far better than I do. If they are interested, everything here is theirs to reuse ([MIT licence](LICENSE), like their own projects).

## Tested on, and reporting a problem

I tested the app on an **iPhone 5s (iOS 12.5.8)**, on an iPhone SE with iOS 15 and on a Xiaomi Redmi 4X (Android), and corrected the bugs I found. **I no longer have the iPhone 5s**: the latest iOS 12 corrections (voice messages, video calls…) could not be tried on it again.

So if something goes wrong, please [open an issue](../../issues/new/choose) with:

1. your phone, its iOS or Android version and how you installed the app;
2. what you did, and what you saw (a screenshot helps: hide faces and names);
3. the **journal**: *Me → Journal → Copy*. It lists what Grindr refused, crashes and sign-in pages that failed (it starts empty with each new version). Read it before posting: it can hold profile numbers.

If the app can't sign in at all, see [Signing in](#signing-in-what-works-december-2026).

## Features

| Area | What works |
|---|---|
| Sign-in | Email and password (and forgotten password), Google, Apple, Facebook, or **from another Free Grind Retro app** already signed in (QR code, which also brings the theme and the saved phrases, see below) |
| Explorer | Nearby grid with distance and last connection on each tile, location on a map (drop a pin, search, or use GPS; saved places), filters (tags and min-max sliders included, one set to save and bring back), 3–5 columns. One tap opens the profile, two taps the conversation, the arrow goes back to the top |
| Terminal | Open Grind's command center: `#ID` profile, `?filters`, `/screen`, `@geohash` |
| Profiles | Photos, details, distance, taps (the one you sent stays lit for 24 hours, as in Grindr), favorite, private note on favorites (kept by Grindr), their Right Now post, ID to copy, block, hide, report |
| **Shared albums** | Albums a profile shared with you, on their profile and in a grid in Messages, with the time left and shortcuts to the profile and the conversation |
| **Photo saving** | Save public profile photos and ordinary chat photos to Photos (Free Grind feature) |
| Messages | Icon filters (unread, favorites, online, Right Now, distance, position, read by the other person) and **oldest first**; pin, mute, mark as read, delete several at once; swipe left to delete, right to pin. **The list keeps your place**: scrolled down or while selecting, rows don't move and a banner counts what arrived (tap it to put the list in order); with a filter, an updated conversation goes up in the same list without moving the screen. A conversation that gets a message after you ticked it is unticked, so nothing new is deleted unseen. The first button opens every filter of the Explorer (age, body, tribes…), applied by the app |
| Conversation | Text, up to 10 photos at once, view-once photos, voice messages (recorded and played in the app), swipe from one received photo to the next, **video calls**, GIF (GIPHY), gaymoji, album sharing with a duration, location (opened in Google Maps, Apple Maps, Waze or the app's own map, chosen in *Me*), saved phrases; replies with quote, reactions, translation, read receipts, typing status, unsend. A received view-once photo can be seen again until the conversation is closed |
| Interest | Taps received, viewers (updated as soon as someone views you) |
| Right Now | Feed with sort, age, position and hosting filters; activate Right Now in one tap, or with a text and a photo |
| My profile | Every section of the official editor: name, text, tags, stats, tribes, expectations, identity, health, social networks, trips |
| Me | My profile, photos, albums, saved phrases; **Settings** in four menus: *App* (theme, language, units, grid columns, 24 app icons, maps app, GIF; cache and journal), *Account* (sign-in type and e-mail, change password or e-mail, sign out, delete the account), *Privacy* (app lock with Touch ID, Face ID or the passcode; location, profile and views, messages and content settings, Grindr's included; blocked and hidden lists), *Notifications and sounds*. Home and travel status are in Edit profile › Travel |
| Notifications | Periodic by default, or instant; on Android also through Google with a companion app (see [Notifications](#notifications)) |

Not saved on purpose: view-once photos and the content of albums other people share with you stay in the app, as their senders intended.

## Privacy

Free Grind Retro is a **client-side app**: your Grindr session stays on your phone. There is no Free Grind Retro server, no account, no telemetry, no analytics, no crash reporting sent back, no shared infrastructure of any kind between users. Everything Grindr-related you see or send goes directly between your phone and Grindr's own servers, exactly as the official app does.

That means:

- **The app has no way to see your messages, your position, your photos or who you talk to.** We never receive anything and we have nothing to leak.
- **The app's journal** (`Me → App → Journal`) is stored on your phone, nowhere else. It records what Grindr refused and sign-in attempts so you can report a bug; you decide whether to share it.
- **Saved places**, the **saved phrases** cache, the **sign-in method/email** (shown in `Me → Account`) and the **theme/colour** choices all live in the phone's local storage.
- **App lock** uses the phone's own biometric or passcode (`Me → Privacy → App lock`). It is not a password sent anywhere.
- **The QR code** (`Me → Open on another device`) opens an account on another Free Grind Retro device without any server involvement: it encodes the session and transfers it over the camera, locally, in a single frame valid 3 minutes.
- **No permission** is requested beyond what each feature needs: location for the grid, camera for photos and the QR scanner, microphone only if you record a voice message, notifications if you turn them on.

The trade-off this implies is in [**Notifications**](#notifications) below: without a server to keep the connection open for you, instant notifications cost battery on your phone. Some other third-party clients choose a shared push server instead — we did not, because such a server would need to hold the session of every user to run.

### The device identity

Like the official app, Free Grind Retro identifies itself to Grindr with a device fingerprint, sent in the `L-Device-Info` header on **every request** (not only at sign-in) and partly echoed in the `User-Agent`. In Free Grind Retro that fingerprint is **entirely synthetic**:

- a random 64-bit **device id** (16 hex characters),
- a random **advertising id** (a UUID), unrelated to your real one,
- a random but coherent fake Android device — model, manufacturer, RAM, screen, Android version — picked once from a built-in list. (Both the iPhone and Android builds present as an Android device.)

No real hardware identifier is ever sent: no IMEI, no Android ID, no Apple IDFV/IDFA. For Grindr it is a **stable pseudonym per install** — it can tie your requests together, but it does not point back to your real phone.

- **How it's kept.** The fingerprint is generated on first launch and stored in `device.json`. It stays the same across sign-out and sign-in: logging out does **not** change it (signing out only removes the saved session, `session.json`).
- **How to change it.** Delete `device.json` to get a fresh random identity on the next launch. In practice that means **reinstalling the app** on iOS (which clears its *Application Support* folder), or **clearing the app's data / reinstalling** on Android.
- **It is not shared by the QR code.** Opening the account on another device (below) transfers the account only; each device keeps its own `device.json`, so two phones on the same account remain two distinct devices to Grindr.

## Notifications

Grindr only sends push notifications to its own app. What Free Grind Retro offers instead, in *Me → Notifications and sounds* (state in December 2026, version 1.4.0):

| | How | Battery | Delay | iPhone | Android |
|---|---|---|---|---|---|
| **Periodic** (default) | The system wakes the app from time to time to read your inbox | Very low | 15 minutes or more, when the system decides | ✅ | ✅ |
| **Instant, on the device** | The app stays connected to Grindr in the background | High: about 15 to 25% more per day on an old iPhone | None | ✅ *Real-time notifications* | ✅ *Instant (on-device)* |
| **Instant, Google Firebase** | Grindr's own push, received by a companion app | Low | None | ❌ | 🧪 *Instant (Google Firebase)* |

- **iPhone, real time**: a silent audio session keeps the app alive. iOS can still close it when memory runs low (phones with 1 GB).
- **Android, on the device**: a permanent notification shows that the app stays connected. It starts again after the phone restarts. Some brands close background apps whatever they do: allow Free Grind Retro in the battery settings.
- A message is announced once, never when you already saw it in the app; muted conversations never notify. Messages are announced, and incoming video calls while the app is connected; received taps are not (see them in *Interest*).
- The sound is the phone's, Free Grind's or none. On Android, the icon in the status bar is the app's mask, or a plain bubble if you chose a disguised app icon.

**No server of ours, on purpose.** Most third-party clients keep a server connected for every user and forward the messages. It saves battery, but whoever runs that server holds your Grindr session and can read everything. Free Grind Retro never does that.

### Android: the FCM companion (optional)

`FreeGrindRetro-<version>-fcm-companion.apk` is a **separate small app**, so that the main one stays free of Google's code. Grindr sends its push through Google (Firebase Cloud Messaging), as for the official app; the companion receives it and only wakes Free Grind Retro up, which then reads your inbox itself. Your Grindr session never leaves the phone. Google sees that a push arrived, as for any app.

**It needs** Android 5.0 or later, and **Google Play Services or microG** (in microG: *Google device registration* and *Cloud Messaging* on).

1. In the app: *Me → Notifications and sounds → Delivery method → Instant (Google Firebase) → Download*.
2. Install the companion, then come back to that page: it turns itself on. The companion has no icon in the launcher, that is normal.
3. The line *Companion app* says **Ready**, *Waiting* or *Failed*; tap it to see why and to try again.

Take the companion from the **same release** as the app: they only talk to each other when signed with the same key.

State: Google registers it correctly on Android 5.0, 6, 8 and 11 (checked on emulators with Google Play Services). Not confirmed yet: a real message received from Grindr, and microG. If nothing comes, use *Instant (on-device)* and [tell me](../../issues/new/choose). It is based on [Open Grind](https://git.opengrind.org/open-grind)'s service.

## Signing in: what works (December 2026)

You stay signed in: the app renews the session by itself, also when the phone wakes up after a long sleep.

On **iOS 15 and later**: every sign-in method of the official app is available in Free Grind Retro — email and password, Google, Apple (Touch ID / Face ID) and Facebook — plus the QR code for opening the account on another device.

On **iOS 12**: email, Google and the QR code work; Apple can't be used (the system Sign in with Apple came with iOS 13 and the web version no longer loads in iOS 12's WebKit), and Facebook needs a workaround (see below).

| | Email and password | Google | Facebook | Apple | From another Free Grind Retro app |
|---|---|---|---|---|---|
| **iOS 15+** | ✅ | ✅ | ✅ | ✅ (Touch ID / Face ID) | Shows or reads the code |
| **iOS 12** | ✅ | ✅ | 🧪 *Browser version* (see below), or the QR code | ❌ | Use this if the others fail |
| **Android 5.0+** | ✅ | ✅ | ✅ | ✅ | Shows or reads the code. Use this if the others fail |

🧪: there, but does not always work.

- **Android**: Google, Apple and Facebook each open their sign-in page inside the app. On an old phone, update *Android System WebView* (or Chrome) first: these pages need a recent one. A custom ROM may need another WebView.

- **Google** on iOS 12 to 13.3 uses iOS's own sign-in window, like the official app.
- **Facebook** on iOS 12: with the default browser, Facebook stops the sign-in after the password, probably on a reCAPTCHA that iOS 12's WebKit can't run. To try: in the bar at the bottom of the Facebook page, **Browser version** lets you present the page as a recent Safari, Chrome or Firefox; it seems to get further. **Careful:** Meta can see this as unusual and flag the account (security check, confirmation by email or SMS, temporary lock). Try one version at a time, don't insist after a refusal, and go back to *This iPhone (default)* if Facebook asks for a check. If it doesn't work, **use the QR code** below.
- **Apple** on iOS 12: not possible. Signing in with Touch ID came with iOS 13, and Apple's web page no longer works in iOS 12's WebKit.

### The QR code: one app to another

*Me → Open on another device* shows a QR code; the other Free Grind Retro app (iPhone or Android) reads it from its sign-in screen. Besides the account, it brings:

- **the theme** (dark, light or automatic, and your colours);
- **the saved phrases**: the device that scans adds the other one's phrases to its own. Grindr keeps saved phrases on the account for its subscribers only, so the code is the way to pass them; scan once in each direction to have the same phrases on both;
- how the account signs in (e-mail, Google, Apple or Facebook) and its e-mail, shown in *Me → Account*.

The code carries the account only — it does **not** transfer the [device identity](#the-device-identity): the device that scans keeps its own, so both phones stay distinct devices to Grindr. The code holds your session token, so treat it as a secret; it is valid 3 minutes.

### If your account can't sign in on the old phone

1. Install Free Grind Retro on a more recent iPhone (a friend's will do) and sign in there.
2. *Me → Open on another device*: a QR code appears.
3. On the old iPhone, tap *From another Free Grind Retro app* on the sign-in screen and point the camera at the code.

The code opens the account without a password: show it to nobody else, and sign out of the borrowed phone afterwards.

## Video calls

Grindr sets up the call and [Agora](https://www.agora.io)'s kit carries picture and sound, as in the official app (about 18 MB). Grindr limits the free time per day. An incoming call rings while the app is open; in the background, only with real-time notifications.

Account creation is not available, as in Open Grind: create the account in the official app or on web.grindr.com.

## Install

Download `FreeGrindRetro-<version>.ipa` from the [latest release](../../releases/latest). The same file serves every method, on iOS 12 and later. Prefer a **permanent** one:

| Method | For | Lasts |
|---|---|---|
| **Jailbreak + AppSync Unified** (recommended on iOS 12–13) | Jailbroken devices | ✅ Permanent (the device must be jailbroken when you open the app) |
| **TrollStore** (recommended from iOS 14) | iOS 14.0 – 16.6.1, 16.7 RC, 17.0 | ✅ Permanent, no jailbreak |
| **Sideload** with an Apple ID | Any other device or version | ⏳ 7 days with a free Apple ID, then sign it again (SideStore does it without a computer); 1 year with a paid developer account |
| **AltStore / SideStore source** | Sideloading with AltStore or SideStore | ⏳ Same as sideloading, with new versions offered as updates in the store |

**Jailbreak + AppSync**: follow the [iOS 12 tutorial](https://github.com/1992Ade/Versions_for_iOS12_Jailbreak_and_AppSync#readme) (jailbreak, AppSync Unified, Filza), then open the `.ipa` in Filza → **Install**.

**TrollStore**: open or share the `.ipa` with [TrollStore](https://github.com/opa334/TrollStore) → **Install**. To update, open the new `.ipa` the same way: it installs over the old one and you stay signed in.

**AltStore / SideStore source**: rather than opening the `.ipa` by hand, add the source once and install from the store:

1. In AltStore or SideStore, open **Sources** and tap **+**.
2. Paste `https://github.com/1992Ade/freegrindretro/releases/latest/download/altstore.json` and confirm.
3. Free Grind Retro appears in the source: tap **Free** (or **Get**) to install it.

New versions then show up in the store's **Updates**, and install over the app (you stay signed in). The source is written automatically from each release's `.ipa`, so it always offers the latest version. SideStore needs iOS 14 or later; on iOS 12 and 13, jailbreak + AppSync stays the simplest.

**Sideload**: [SideStore](https://sidestore.io) is the one I recommend on iOS 14 and later. You need a computer only once, to install it; after that it signs the app again **on the iPhone itself**, without a computer. Its companion app LocalDevVPN must be on while it does so. Then add the source above, or open the `.ipa` in SideStore.

On iOS 12 and 13, or if you prefer a computer: [Plume Impactor](https://github.com/khcrysalis/PlumeImpactor/releases) (or Sideloadly, AltStore) with your Apple ID, then trust it in *Settings → General → Device Management*. Install the new signature **over** the app, without deleting it, to stay signed in.

### Android

Android 5.0 or later. Download from the same [release](../../releases/latest):

| File | For |
|---|---|
| `…-android-universal.apk` | Every phone. If unsure, take this one (it is larger) |
| `…-android-arm64-v8a.apk` | Most phones since 2015 |
| `…-android-armeabi-v7a.apk` | Older 32-bit phones |
| `…-android-x86.apk`, `…-android-x86_64.apk` | Emulators and a few tablets |
| `…-fcm-companion.apk` | Optional, with one of the files above: [instant notifications through Google](#android-the-fcm-companion-optional) |

1. Open the file on the phone and allow installing from that app (browser or file manager) when Android asks.
2. Play Protect may warn about an unknown app: *More details → Install anyway*.
3. To update, install the new file over the old one, and the companion of the same release if you use it: they are all signed with the same key, and you stay signed in.

No Google service is needed, except for the companion.

## Build

GitHub Actions (`.github/workflows/build.yml`) builds the Rust core for `aarch64-apple-ios` with an iOS 12.0 deployment target, fetches Open Grind's Google sign-in relay (rewritten for iOS 12's JavaScript with esbuild), builds the app with Theos (iOS 16.5 SDK, deployment target 12.0) and publishes the `.ipa`. `.github/workflows/android.yml` builds the core for the four processor types, the `.apk` files and the companion. [`tools/ui-check`](tools/ui-check) opens the screens of both apps with invented data, to look for crashes.

## Credits

- [Open Grind](https://git.opengrind.org/open-grind/open-grind) and [grindr.rs](https://git.opengrind.org/open-grind/grindr.rs), Open Grind Governance and contributors (MIT): API library, sign-in flows (`Resources/oauth_init.js`), endpoint reference.
- [Free Grind](https://github.com/imaoreo/free-grind) by imaoreo (MIT): name, icon, colors, album and photo-saving features.
- Interface icons (`Resources/ic-*`): [Phosphor Icons](https://phosphoricons.com) (MIT); the Right Now splash is Open Grind's.
- Notification sound (`Resources/free_grind_message.caf`): Free Grind's.
- App icons (`Resources/disguise-*`): Open Grind's discreet icons, CC0, with glyphs from
  Boxicons, coolicons, Phosphor Icons, Tabler Icons (MIT), Material Design Icons, Google Material Icons, Remix Icon, Noto Emoji (Apache 2.0),
  [Solar](https://www.figma.com/community/file/1166831539721848736) by 480 Design, [Streamline Core](https://streamlinehq.com), [Twemoji](https://github.com/jdecked/twemoji) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)),
  a fishing pole by [Delapouite](https://game-icons.net), modified ([CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)) and Health Icons (CC0). Details in Open Grind's [ARTWORK.md](https://github.com/VityaSchel/open-grind/blob/main/ARTWORK.md).
- Video calls: Agora RTC SDK 4.5.2 for iOS, © Agora, downloaded from Agora when the app is built, under [its own terms](https://www.agora.io/en/terms-of-service/).
- License texts: [`licenses/`](licenses).

Not affiliated with or endorsed by Grindr LLC. Using an unofficial client may break Grindr's Terms of Service; your account could be restricted.

## License

My code is under the [MIT licence](LICENSE): use it, change it and share it, keeping the notice. The parts listed in the credits (core library, icons, sound, Agora's kit) keep their own licences.
