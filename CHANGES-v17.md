# v17 - 25 customisations in Developer options

Settings > tap the version 7 times > Developer options. Every switch applies at once and is saved on the phone. "Reset all 25 customisations" puts everything back.

Look: 1 Accent colour, 2 App theme (phone/light/dark), 3 Pure black background, 4 Corner roundness, 5 Text size, 6 Display size, 7 Font style, 8 Bold text, 9 Line spacing in replies
Motion: 10 Appear animations, 11 Press bounce, 12 Breathing mic button, 13 Orb spin, 14 Orb size
Chat: 15 Typing speed, 16 Auto-scroll, 17 Chat text size, 18 Vibrate on send, 19 Message bubble width, 20 Reply buttons
Screen and window: 21 Keep screen on, 22 Full screen, 23 Block screenshots, 24 Rotation lock, 25 Brightness in Mevora

New file: ui/DevPrefs.kt. Changed: DevOptions.kt, Theme.kt, Glass.kt, Motion.kt, Brand.kt, HomeScreen.kt.
Not built or run here (no Gradle in this environment): build it once with ./gradlew assembleDebug before pushing.
