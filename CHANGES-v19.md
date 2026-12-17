# v19 - Font style and Mevora keyboard in Settings

Settings > Look and control:
- Font style: 8 styles (Default, Serif, Mono, Cursive, Casual, Condensed, Light, Heavy) with a live preview, plus text size and bold.
- Keyboard: Mevora's own keyboard for the message box, only inside the app. Pages: letters, symbols, more symbols, emoji. Shift with caps lock (double tap), hold Backspace to repeat, Paste and Clear on the top strip, Enter sends (follows Developer options "Enter key sends"). Settings: on/off, colours (Glass, Accent, Solid), key height, key roundness, vibrate on keys, number row, emoji key, and a "Try it" box.

New file: ui/MevoraKeyboard.kt. Changed: DevPrefs.kt (fonts, keyboard settings), SettingsScreen.kt, HomeScreen.kt, Theme.kt, DevOptions.kt.
The keyboard edits the end of the text (typing and delete work at the end, like a chat box). Other text fields in Settings still use the phone's keyboard.
Not compiled here: run ./gradlew assembleDebug before pushing.
