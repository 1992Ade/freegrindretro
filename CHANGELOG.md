# Changelog

## 1.4.5

**iPhone and Android**
- **Explorer sorted by distance**: each loaded batch is ordered nearest first (like Open Grind rc.3). Profiles already shown above stay in place, and a profile that hides its distance keeps the spot Grindr gave it.
- **Age verification and other restrictions**: when Grindr signs you in but the account is restricted (an age check required in some regions, a suspension, an anti-fraud rejection), the app now says which, plainly, and lets you continue. Free Grind Retro does not do or bypass age verification — it points you to the official app for that.
- **Honduras bypass** (for view-once photos and unsend): a random point inside Honduras each time instead of always the same spot, and while it is on, a message goes as a normal request rather than over the live connection, which would keep the old limits — the two fixes Open Grind made in rc.3.
- **Conversations**: no more missed messages when coming back to the app or after the connection was cut: an open conversation asks for what came meanwhile, without holes in the thread (as Open Grind rc.3 fixed).
- **Messages on their way**: when the live connection does not answer, the message now goes at once as a normal request instead of waiting; a photo or voice message whose upload ends after the conversation was closed no longer stops on an error window.
- **Messages**: the exact time under each message, written as the app's language writes it (the day is already in the thread). The list of conversations keeps the time since the last message.
- **Albums**: a permanent album no longer says it is ephemeral. Whether an album's share ends, and when, now comes from Grindr's list of the albums the person shares with you (and from the album itself), not from the message's date; the time left shows on the album's message before it is opened. An album already kept on the phone opens at once, without network, then is brought up to date. A refusal from Grindr (for example beyond the albums a free account may open) no longer deletes the copy kept on the phone: it goes only if the album is really no longer shared with you.
- **Textured background**: the wider gaps get small circles, filled or empty, of varying size; the music note is gone.

**Android**
- **Videos**: no more "This phone cannot show this video's picture" over a video that plays; the message only shows if the picture really cannot be shown.

## 1.4.4

Everything since 1.4.0: messages that wait for the network, a textured background in conversations, videos that play on more phones, video call buttons on Android, a clearer maps list, and safer update downloads.

**iPhone and Android**
- **Messages on their way**: a message being sent keeps going after you leave the conversation. If the phone was offline (or Grindr did not answer), it stays in the conversation as "Waiting for the network" and leaves by itself as soon as it can: when the app opens, when the connection comes back, and with the background check. You can also send it right away or delete it. A message that Grindr refused (too far, a limit of free accounts…) still waits for you with "Not sent, tap to try again". Messages on their way are kept on the phone, even if the app is closed.
- **Textured background** in conversations: small drawings behind the messages (the app's mask and icons), in the background's own colour, a little darker on a light background and a little lighter on a dark one, so that it follows any colour chosen. On by default; *Me > Theme > Conversations > Textured background* turns it off.
- **Maps app**: the list in *Me* now starts with "Ask each time" and "In the app", then the maps apps installed, with the Google Maps website last. "Ask each time" shows that same list at each place opened, on iPhone too (Android used to show the system chooser).
- **Update downloads**: the file is checked against the size GitHub announces (and tried once more on Android) before it is handed to the installer, so a download cut short no longer ends in "package invalid".

**Android**
- **Videos**: some videos played with sound over a black picture. The video player now uses ExoPlayer; when the phone's own decoder fails (for example 1080p at 50 fps on an older chip), the video plays again with Android's software decoder, from where it stopped (smoother on recent phones, a little slow on older ones). If the phone really cannot decode the picture, the sound still plays and the video says so; the format and the phone's decoders are noted in the journal (`video.error`).
- **Video calls**: the same buttons as on the iPhone. While it rings: decline (a red phone put down) and answer (green, with the camera). During the call: microphone, camera, switch camera, then hang up in red, last. Back no longer ends the call without asking.

**iPhone**
- **Videos**: videos whose link has no extension no longer stay black (the file was saved as sound only).

## 1.4.0

Distant profiles reachable again, a new core, update notifications, and a long list of fixes so that Android behaves like the iPhone.

**iPhone and Android**
- **Distant profiles**: since mid-December Grindr only lets free accounts favorite, tap and message people near them (HTTP 403 otherwise). Like Open Grind, the app now unlocks the person by loading a grid filtered to their exact age and genders, then tries again. When that is not enough, a clear message replaces "HTTP 403". It cannot reach people who hide their age.
- **Core**: Open Grind's grindr.rs 0.39 (Grindr 26.29).
- **Update notifications**: the app checks GitHub at most once a day and says when a new version is out. Android downloads the .apk of the phone's kind and opens Android's installer (data kept). iPhone installs through TrollStore when it is there, or downloads the .ipa for Filza. Can be turned off in *Me > Notifications and sounds > New versions*.
- **Typing indicator**: your own typing is no longer sent (Grindr refused it in many conversations). The other person's is still shown.
- **Ephemeral albums**: shown as such ("Ephemeral album") with the time left. Once opened, the album is kept on the phone until it expires, so that a failed load no longer costs the one look you were given. It is deleted when it expires or when the share ends. View-once albums (no timer) open again: their content is now asked before the view is recorded, as Grindr refuses everything after it.
- **Explorer**: when scrolling down loads a new batch, the profiles already loaded are refreshed too (at most every 2 minutes), without moving: once the grid stands still, the profile at the top of the screen stays there while online dots, distances and newcomers update. The grid no longer stops early after a distant profile was opened or after the app was reopened: the pages shown are asked again from the first one before the next batch. Where the grid ends is noted in the journal (`explorer.end`).
- **View-once photos**: a photo that failed to load can be tried again while the conversation is open.
- **Albums**: swipe from one photo or video to the next.
- **Messages**: new "Nearest first" sort (location icon), next to "Oldest first". "Oldest first" now sorts the whole list properly while the pages load. The "Refresh" banner can be swiped away upwards.
- **Blocking from a conversation** goes back to the person's profile, shown as blocked with Unblock.
- **Maps**: the maps apps installed come first; "Google Maps (website)" stays last, as a backup.
- **iPhone**: "Save the photo" in a photo's long-press menu. The Messages / Albums switch reacts around and between its two parts.

**Android**
- Back no longer leaves the app: it goes back to the Explorer, then stays there (Home leaves).
- Explorer: no more jumps to the top by itself, coming back from a profile or a conversation included. The list and its position come back after the app was closed in the background. Tapping the Explorer tab no longer scrolls (the arrow at the top does).
- Photo viewer: pinch and double-tap zoom, the same bar on iOS and Android (round close button, counter centred at the top, save icon alone on the right; on iOS a video now goes straight into Photos too), and no more crash on very large photos ("trying to draw too large bitmap").
- Messages: Back ends a selection.
- Videos: new player, for videos that stayed black with sound playing; a thin bar at the bottom, hidden until you tap.
- Maps apps were not found on Android 11 and later (only the website was offered).
- Messages / Albums, Taps / Viewed me, and the four Explorer filters react on the whole height of the bar.
- Messages and private notes opened from a profile work again (the profile was missing). "Message" goes back to an open conversation instead of opening it twice. Several photos are sent in the order picked. Messages go through the real-time connection when it is up, like on the iPhone.

## 1.3.8

Mostly adjustments so that the Android and iPhone versions behave the same, and the first release of the **Android FCM companion** for instant notifications.

**Android: notifications companion (FCM)**
- `FreeGrindRetro-1.3.8-fcm-companion.apk`: a small separate app that receives Grindr's own push through Google Firebase and wakes Free Grind Retro up. Nothing goes through a third-party server. Android 5.0 or later (like the app), with Google Play Services or microG (Cloud Messaging on).
- To turn it on: *Me > Notifications and sounds > Delivery method > Instant (Google Firebase)*. The page offers the download, turns itself on once the companion is installed, then shows where it stands (waiting, ready, failed and why), with a button to try again.
- Checked: Google registers it on Android 5.0, 6, 8 and 11. Not yet confirmed with real messages on many phones: the two other methods (periodic, instant on-device) are still there.

**iPhone and Android**
- **Location**: a round on/off button and a small status line replace the big panel at the bottom.
- **Profiles**: swipe from one profile to the next, with the neighbours loaded in advance; the action bar takes the place of the tabs.
- "•••" for menus everywhere; vertical dots in the main colour to select conversations and albums; albums' padlock at the bottom right.
- Filter icon grey when nothing is filtered.
- Hidden and blocked profiles: the date shown was wrong, it is gone.
- **Right Now**: the age filter can be cleared (a cross at the top on the iPhone, "Clear" in the pop-up on Android).
- When the phone wakes up, pages no longer fail for a few seconds with "HTTP 401": the session is renewed again and the request sent once more, on new connections.
- Journal: emptied by a new version, repeated lines grouped (×5), and no more lines for what is normal (functions Grindr keeps for its subscribers, a conversation or an album closed by the other person).

**iPhone**
- App icon: changing it failed on TrollStore installs (missing identity in the signature).
- Location: your real position is blue, no longer orange.
- Back button: the arrow alone, so it no longer hides the title. Explorer's icons sit further to the right.
- "+" to create an album when sharing one from a conversation.
- Location takes the whole screen (no tabs at the bottom).
- Saved phrases in the settings: handles always there to sort, swipe to delete, no more "Edit" mode.
- Theme colours: the same spectrum as on Android, on every iOS version, in place of the shortcut to Apple's picker.

**Languages**
- All the texts were checked: two unclosed texts could make the iPhone app fall back to English in German and Chinese; the button that sends a photo as view-once only showed "x"; several wrong words.

**Android: whole code read again, bugs fixed**
- Photos taken upright no longer arrive lying on their side (chat, albums, profile, Right Now).
- Notifications: the same message is no longer announced twice, nor one already seen in the app; they work again after the phone restarts, and real-time mode survives when Android closes the app for lack of memory.
- Several cases where the app could close by itself (broken picture, answer that comes after leaving a page, no browser, notification service refused).
- Less network and battery: hidden pages stopped listening, fewer inbox requests. Pictures kept on the phone are limited to 150 MB.
- Right Now: no more empty yellow dot at the end of the rows.
- Deleting conversations: if the last check for new messages fails, nothing is deleted (iPhone too). Nobody twice in the grid (iPhone too). Water is blue on the dark map.

**Android**
- Quick filters (age, role…) open in small pop-ups sized to their content; texts and dialogs are a little smaller.
- Messages and albums: "Done" is much easier to hit when selecting, and the selector is centred. The picture of profiles without a photo is sharp. The last letter of short texts is no longer cut.
- The FCM companion has its own icon: the app's mask with a bell.
- Android 5: texts with a number or a name were garbled ("ulld items", "Now: ulls"); the switches are in the main colour. All the main screens were opened on Android 5.0.
- Disguised app icons fill the launcher's shape instead of a small square.
- Saved phrases: a sheet at the bottom in conversations; in the settings, drag by the handle to sort and swipe to the left to delete. Swipe also unblocks and unhides.
- Delivery method for notifications: clearer names, and what each one costs in battery.
- A received location opens on a map in the app. New pin on the map. Colour spectrum in the theme.

## 1.3.7

**Build 18: iPhone and Android**
- **Filters**: age, height and weight are double min-max sliders; new **Tags** filter; coloured signs for Favorites, Online and Right Now; three buttons: clear everything (cross), save these filters (plus), bring the saved ones back (heart). Same for the Messages filters, and the age filter of Right Now is the same double slider.
- **Explorer**: the "back to top" arrow is always there, grey at the top and in the main colour once scrolled; the buttons keep their size.
- **Location**: round buttons on the map (saved places, save the pin, remove it, centre on it, my position), in the main colour.
- **Profiles**: the favorite / taps / message bar stays at the bottom; Edit profile and My photos too on your own. The private note is next to the name only (no longer in the menu).
- **Me**: Edit profile is only on your profile; the GIF search switch is in Privacy > Messages. Long texts are justified. Hidden profiles show their photo.
- Shared albums: number of photos and videos at the top left.
- iPhone: when selecting conversations or albums, the action bar is now really at the very bottom.

**Build 18: Android, redone from the iPhone app**
- Explorer, filters, profiles, Right Now, Interest, Messages, albums, conversation, Me, privacy, notifications and sounds, theme, profile editor, location, private photos, saved phrases and app icon: same functions and same layout as on the iPhone.
- **Fixed: the app closed, and could not be opened again, once the app lock was on.**
- Fixed: open conversations did not get new messages live; older messages did not load; the places search used an address Grindr no longer has.
- Messages: read state, time and distance in the list. Conversation: day labels, "Read", failed messages to send again, voice messages with a progress bar, view-once states, received photos.
- Notifications: the app's mask as the small icon in the status bar (a plain bubble with a disguised app icon).
- Sounds: the phone's own and Free Grind's, for sending, receiving and calls. 24 app icons. Colour swatches in the theme.

**Fixes**
- "Unsend for everyone (Honduras)" now actually removes the message. The entitlement is granted on the account's location, not only the session's geohash, so — like Open Grind — the location is moved to Honduras (and the session refreshed) before the unsend, then both are moved back to the real location right after. Before this, the switch could be on yet the unsend still hit Grindr's paywall.
- View-once photos you sent can be reopened again, on Android too (they already could on iOS), the same way Grindr's own app lets the sender look back at them.
- Shared-album tiles show the owner's photo centred on the tile instead of tucked in the top-left corner (Android now shows it as well).

**Fixes (build 15)**
- Fixed the crash that closed the app when opening the Messages tab (the quick-filter list was read before it was ready).
- Opening a conversation no longer fails with a bad request when your own id isn't known yet; a fresh, empty conversation just opens empty, like iOS.
- The attach **Photo** button now opens your Grindr saved photos (the drawer) with an Add tile for a new one from the device, instead of jumping straight to the gallery — matching the iPhone app.
- Quick-filter chips (Explorer and Messages) are always a grey bubble, outlined in the accent colour when active — on iOS too.
- The grid's top bar now matches the iPhone: location pin on the left, quick-filter chips in the middle, Terminal and the full filters on the right.
- When selecting conversations or albums, the action bar sits flush at the very bottom (the tab bar steps aside), on iOS and Android.
- The theme colour sliders now show their range as a gradient (rainbow hue, grey→colour, etc.), like the iPhone.
- Dialogs have rounded corners; the map location pin uses the app's own pin instead of the default marker.

**Android catching up to the iPhone app**
- Terminal (command center) on the grid, like the iPhone app: `#12345` opens a profile, `?online=true&age=25-40&position=top` filters the grid, `/messages` jumps to a screen, `@u09tvw` moves to a geohash. A pin button on the grid opens Location, and a Terminal button opens the command center.
- Crash catcher: if the app closes unexpectedly, the next launch shows the full error with a Copy/Share button, and the app always reopens (a tab that crashed no longer traps the app shut). Helps report and fix crashes without a computer.

## 1.3.6

**Messages**
- New "Unsend for everyone (Honduras)" switch in Me → Privacy. Off by default. Turning it on lets you unsend any message you sent, without a Grindr subscription. At the moment of unsend (and only then), the session is briefly refreshed with a Honduras geohash so Grindr grants that region's free-unsend entitlement, the unsend is sent, and the session is refreshed back at once — the account is never shown as being in Honduras for more than one call. Mirrors what Open Grind does. Account flagging is possible if the user pays a Grindr subscription tied to another country, and the switch warns about it.
- The "Unsend for everyone" menu item on a message now asks for confirmation before sending the request.

## 1.3.5

**Messages**
- The list no longer jumps around: scrolled down, oldest first or while selecting, rows keep their place and a banner at the top counts what moved or arrived. Tap it, or pull down, to put the list in order.
- With a filter, a conversation that gets a message, or that you answer, goes up in the same filtered list; the screen stays where you were and no row disappears under your finger (an answered one stays in Unread until you refresh).
- Ticked conversations that receive a message while you select are unticked. Before deleting, the app checks again and keeps those unless you choose "Delete anyway".
- Deleted conversations leave the list one by one, the others stay put.
- Swipe a conversation left to delete it at once (no question, the long swipe already says it); swipe right to pin or unpin it.
- New "Oldest first" button next to the filters, to answer old conversations in order.
- Larger photos (about a third) in Messages, Interest and Right Now.

**Profiles and taps**
- A tap you sent stays lit for 24 hours, as in Grindr; tapping again tells you when you can, instead of "HTTP 425".
- A person's Right Now post is shown on their profile.
- "Viewed me" updates as soon as someone views your profile (it was only in the journal of unknown events).

**Saved phrases**
- Brought along by the QR code: the device that scans joins the other device's phrases to its own. (Grindr keeps saved phrases on the account for its subscribers; the app no longer retries when it refuses.)
- Choosing a saved phrase replaces the text being written, ready to send.

**Signing in with the QR code**
- The theme (mode and colours) comes along: the device that scans takes the one of the device that shows the code.

**Me**
- Three blocks: my profile; the settings (Account, Notifications and sounds, Display); the QR code (icon at the right), updates and about on their own.
- Sign out and Delete my account are in Account. Display: App lock, GIF, read receipts and typing switches with the other display settings; cache and journal alone at the bottom.

**Android**
- Me laid out like the iPhone, with the same submenus (Back closes them); change password or e-mail, delete the account.
- Sign in with Apple (Apple's page inside the app).
- Message menu: "Delete for me", and "Unsend for everyone" (Grindr keeps it for subscribers; the app says so).
- Edit profile and My photos, video calls, Google and Facebook sign-in in the phone's browser.
- Everything above.
