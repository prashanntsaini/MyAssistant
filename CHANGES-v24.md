# v24 - Contacts book and a fast messaging lane

## Settings > Contacts (new row, "How you use Mevora")
- Each person: Name, Nickname, Instagram username, WhatsApp number, Mobile number, Telegram (username or number).
- Add / edit / delete. Handles are cleaned on save ("@name", "instagram.com/name/", "t.me/name" all become "name"); wrong input is explained instead of saved.
- Import: **From phone** (name, nickname, mobile, plus any WhatsApp / Instagram / Telegram entry the phone already has), **From file** (.vcf from Google Contacts or iPhone, or .csv with columns Name, Nickname, Instagram, WhatsApp, Mobile, Telegram; Google Contacts' own CSV also works).
- Import never overwrites what you typed: a person already saved (same number, Instagram or name) only gets empty fields filled.
- Stored in the app's private folder (contact_book.json). It is not sent anywhere by Mevora itself.

## "Deepanshu ko Instagram par message bhejo ki bhai kya kar raha hai"
- `FastPath` now reads this sentence with no AI call (Hinglish, Hindi script and English: "X ko insta pe message bhej: ...", "instagram par X ko ... bhej do ki ...", "send '...' to X on instagram", "message X on instagram: ...").
- New tool `message_contact(app, name, text)`: finds the person by name, nickname or learned alias, picks the Instagram / WhatsApp / Telegram handle, then uses the existing `send_message`. The AI also has this tool, so sentences the rules do not read still work.
- Two people with the same name: it asks which one. Not saved: it says so and points to Settings > Contacts. No handle for that app: it says which one is missing.
- The brain learns: after a successful send, the name you actually said (for example "dipanshu bhai") is stored as an alias, so next time it matches at once.
- Telegram contacts saved as a number open by number (tg://resolve?phone=...).

## Speed
- New Action speed **Rapid** (Settings > Screen control, and on the Contacts page). In this lane: no human-like random 1.5-6 s waits, the screen is checked every 40 ms instead of every 500 ms, the post-send check is polled instead of a fixed 1.2 s wait, and the typing box is re-found if the chat redraws. The reply says how long the whole send took ("Message sent. (1.4 s in total)").
- New switch **Send without asking** (off by default): for people saved in Contacts the Yes / No question is skipped. The one-message-per-command rule and the daily message cap still apply.

## Files
New: data/ContactBook.kt, data/ContactImport.kt, ui/ContactsPage.kt.
Changed: control/UiController.kt, agent/Tools.kt, agent/FastPath.kt, agent/AgentLoop.kt, agent/SkillCatalog.kt, visual/VisualState.kt, data/SettingsStore.kt, ui/SettingsScreen.kt.

Not compiled here (no Android SDK). The pure parts (sentence reading, .vcf / .csv reading, name matching) were compiled and run separately against 16 sample sentences and sample files. Run ./gradlew assembleDebug and test on the phone. Instagram changes its view ids and loading time between versions, so the real speed depends on how fast Instagram opens the chat.
