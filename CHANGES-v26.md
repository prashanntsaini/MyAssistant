# v26 - Browser Spotify and Telegram, a brain that reads screen structure, WhatsApp stays live, YouTube ends with bye

## Browser sites (Spotify Web, Telegram Web, plus YouTube and WhatsApp Web)
- New `control/WebSites.kt`: how each site is built (parts, controls, login screens), its page addresses, and the words its buttons use. Chrome, Firefox, Brave, Edge, Samsung Internet and others are recognised, and the page is known from the address bar.
- `AppKnowledge` now works on a website too (key `web:spotify`, `web:telegram` ...). New controls everywhere: pause, next, previous, shuffle. Telegram app ids added.
- Spotify never stalls: the Spotify app is tried first (waits for sound, presses Play up to 3 times), then **Spotify Web Player in the browser** (search page, dismisses "Get the app" banners, taps the first Play), then YouTube. If Spotify asks for a login, the owner is told; the assistant never logs in.
- Telegram: if the Telegram app is missing, `send_message` / `message_contact` use **Telegram Web** (public usernames). The page's own message box is used, not the address bar. Sending is still confirmed by Yes / No.
- Safety: banking, payment, tax, ID and account-login pages in a browser are never read or controlled. Spotify / Telegram / YouTube / WhatsApp on the web follow the same switch as their apps (or the browser's switch in Settings > Screen control apps). New installs allow Spotify; browsers themselves are not allowed by default, so other pages stay off until the owner allows the browser. Existing installs: switch Spotify on in Settings > Screen control apps.

## The brain reads structure (a lot more)
- New `control/ScreenBrain.kt`: `read_screen` now also returns a `screen` part: kind of screen (chat, chat_list, music_player, video_player, search_results, login, popup, feed, list, form, empty), top / middle / bottom parts, the message box node (`composer`), the last 6 messages of an open chat, unread count, blockers (login, codes) and the next sensible step. Codes are hidden before anything leaves the phone.
- New `agent/BrainKnowledge.kt` (on the phone, no AI call): "spotify web ka structure", "telegram app kaise dikhta hai", "whatsapp ka structure", "youtube web layout"; calendar: "kal ki date", "10 din baad ki date", "5 days ago", "naye saal mein kitne din", "is saal kitne din bache", "2028 leap year hai", "kaun sa week hai", "weekend kab hai"; "brain kitna bada hai".
- The AI prompt (typed and Live) now carries the structure of every site and how to use the `screen` part.

## WhatsApp / chats stay live
- Settings > Live > **Stay live in chats** (on): while WhatsApp, Telegram or Instagram is in front, Live waits 10 minutes of quiet instead of 90 seconds, and the prompt tells it to stay in the chat, keep listening after a send, and end only when the owner says bye.

## YouTube ends with a bye
- Settings > Live > **Say bye after a YouTube video starts** (on): when `play_song` really started a YouTube video, or Play was tapped on a YouTube screen, Live says one short bye and closes, so it does not talk over the video (closed after 9 s at the latest).

## Files
New: control/WebSites.kt, control/ScreenBrain.kt, agent/BrainKnowledge.kt, tests/brain/ (Main.kt, Main2.kt, run.sh).
Changed: control/AppKnowledge.kt, control/UiController.kt, control/UiPolicy.kt, device/SongPlayer.kt, agent/Tools.kt, agent/LocalBrain.kt, agent/AgentLoop.kt, live/LiveSession.kt, data/SettingsStore.kt, ui/SettingsScreen.kt, AndroidManifest.xml (browser visibility).

## Notes
- Not compiled with the Android SDK (none here). The pure parts (WebSites, ScreenBrain, BrainKnowledge) were compiled with kotlinc 2.0.21 and pass 48 checks (`tests/brain/run.sh`). Run `./gradlew assembleDebug` and send the exact text of any red error.
- Web pages change: Spotify and Telegram can rename labels. The label lists in WebSites.kt are the one place to fix.
- A phone browser may show Spotify's mobile page without a web player; "Request desktop site" in the browser menu fixes that.
