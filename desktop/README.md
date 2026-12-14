# Mevora for Windows (desktop)

Same Mind, Life, Special and Today features as the Android app, plus a Commands tab where you type the same Hindi/Hinglish phrases ("mood 4", "7 ghante soya", "Rahul se baat ho gayi").
Not on desktop: calls, SMS, screen control, wake word and the AI chat (they need a phone).

## Run (Windows)
1. Install a JDK 17 or newer (https://adoptium.net).
2. Double-click `run-windows.bat`. The first run downloads Gradle and Kotlin, so it needs internet once.

## Make an .exe
Double-click `build-exe-windows.bat`. You get `dist\Mevora\Mevora.exe`; copy the whole `Mevora` folder anywhere. No installer or WiX needed.

## Your data
Saved in `%APPDATA%\Mevora` as small JSON files. Delete that folder to start fresh.

## How it shares code with Android
`LifeStore.kt`, `SpecialStore.kt`, `Lang.kt` and `Spelling.kt` are copied from `../app/src/main/java/...` at build time, so one fix in the Android code reaches Windows too. `src/main/kotlin/shim` holds tiny desktop versions of the Android classes they use (preferences, org.json).
Not yet built with Gradle here (no internet); the code was compiled with the Kotlin compiler and run on a virtual screen. If Gradle shows an error, send me the exact text.
