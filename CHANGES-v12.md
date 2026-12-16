# v12 (version 5.1): small AI on the phone, background tasks, startup permissions, editable messages

Not compiled here (no Android SDK, no network). If Android Studio shows a red error, send the exact line.

- **Small AI on the phone** (`agent/OnDeviceBrain.kt`, Settings > Screen control > "Small AI on this phone").
  A small model (MediaPipe LLM Inference, `.task` file such as Gemma 3 1B int4 or Qwen 2.5 0.5B) reads the command and picks
  one of nine safe tasks (alarm, timer, reminder, Wi-Fi/Bluetooth/torch/DND/brightness/volume, list item, expense, water,
  music control, phone status). The app checks every number before running it. Calls, messages, payments and anything unclear
  go on to the main AI as before. The model file is NOT inside the app: download it, then "Choose model file" in Settings.
  Order of handling: built-in rules > quick tasks > small AI > main AI.
- **Quick tasks in the background** (Settings > "Quick tasks in background", on by default): no glow, no speaking,
  only a small toast, and the chat entry is still saved.
- **Permission popup at first start** (`ui/StartupPermissions.kt`): one explanation box, then Android's own Allow boxes for
  microphone, contacts, phone, SMS, calendar, location and notifications. Special access (screen control, overlay,
  notification access) stays in Settings > Permissions.
- **Messages you send can be edited and copied.** Under your own chat message there is now a Copy icon beside Edit.
  An SMS the assistant is about to send opens in an editable box (Copy / Cancel / Send); the edited text is what goes out.
  WhatsApp, Telegram and Instagram messages are typed into the app itself, so you edit them there before the Yes/No question.
- **Calmer thinking indicator:** three dots and one short line, like a normal chat.
- **System prompt:** developer and Apaar Group details are told ONLY when asked, in at least 150 words, from the facts in
  `agent/ApaarProfile.kt`, ending with "how can I help you?". Spelling is now "Apaar Group" everywhere.
  Add real facts (year, city, vision, contact) to `extraFacts` in that file; the assistant never invents any.
  New "chat is the main way" block: do big jobs step by step with the tools.
- **Model downloads inside the app:** Settings > Screen control > "Download model (about 550 MB)" fetches the free
  Qwen 2.5 0.5B int8 model (Apache-2.0) from Hugging Face, with a percentage and a cancel button, saves it privately and
  switches the small AI on by itself. Choosing your own .task file still works.
- **Offline answers:** with no internet (or when the online AI cannot be reached), the model on the phone writes the full
  answer itself (about 200 to 350 words, in your language, with your last two chats as context) and adds a short note that it
  was written offline. It cannot search the web, so it says so for news, prices and scores. Needs the model downloaded and
  "Small AI on this phone" on. Adds the ACCESS_NETWORK_STATE permission (no popup).
- **Phone AI is the backup, never the first choice.** It acts only when there is no internet, no token, or every online AI
  failed before doing anything. Then it does the simple task or writes the full answer. The message "No model could answer"
  is gone; if the phone model is not ready yet, a calm message says what is happening (for example the download percentage).
- **Model downloads at app start by itself**, only on Wi-Fi (never mobile data), and a broken download continues where it stopped.
  Removing the model in Settings stops the automatic download; the Download button turns it back on.
- Fixed: quick tasks done by the built-in rules are again finished quietly in the background.
