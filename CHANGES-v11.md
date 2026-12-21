# v11 (version 5.0): glass look, iPhone-style settings, chats saved, dictionary, small helper

Not compiled here (no Android SDK). If Android Studio shows a red error, send the exact line.

- **Glass look (iPhone style).** A soft colour glow sits behind the whole app. The bottom bar, the cards, the input bar,
  the suggestion cards and the settings groups are translucent glass with a thin lit edge (`ui/Glass.kt`).
  It is translucency, not real blur, so it works on every Android version and is light on the battery.
- **Settings in iPhone / Instagram order.** Search bar, a profile card, then grouped blocks with small grey titles
  (Your assistant, How you use it, Look and control, Advanced). Every row has a coloured icon tile, an arrow and a value.
  Switches are iOS green. The version shows at the bottom ("Mevora • Version 5.0 (50)") and in Settings > About.
- **Permissions screen redone** in the same style: a summary ("6 of 14 allowed"), "App permissions", "Special access",
  "Background" and "Default assistant" groups. Each row shows a green "Allowed" or a blue "Allow". Same permissions as before.
- **Chats are saved on the phone** (`chats.json`, up to 1,000, newest 300 shown). They come back after closing the app or
  restarting the phone. Settings > About shows how many are saved and can delete them.
- **Dictionary: 5,100+ English and Hinglish words** (`assets/words.txt`) and **480+ "wrong = right" fixes**
  (`assets/variants.txt`, e.g. nhi = nahi, krdo = kar do, whatsup = whatsapp, mevora spelled five ways).
  What you speak is fixed after your own taught corrections. Typed or spoken commands are also cleaned before the quick-task
  rules, so "alarm krdo" and "torch chalu kro" work. The fixer touches only a word that is not in the dictionary and is one
  letter away from the right one; names after "call", "open", "play" or before "ko", "se", "ka" are left alone.
  To add words, add lines to the two files. Nothing else needs to change.
- **Small helper on the phone** (`agent/LocalBrain.kt`). No internet, no key, no download. Answers time, date, day, battery,
  coin, dice, hello, thanks, "who are you" by itself, in English or Hinglish, and anything else goes on as before.
  It follows the "Quick tasks" switch. It is rule-based, not a neural network.
