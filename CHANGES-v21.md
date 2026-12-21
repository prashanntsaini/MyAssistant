# v21 - App Knowledge (fast, no screenshots, no guessing)

## Problem
Online AIs need a screenshot ("frame") every step and still guess where to tap (for example full screen).

## What changed
- New `control/AppKnowledge.kt`: built-in playbooks of common controls (fullscreen, exit_fullscreen, like, skip_ad, mute, captions, search, close, more). Matches by view id and by English/Hindi label from the accessibility tree, so no screenshot is needed.
- Known ids for YouTube, Instagram, WhatsApp, Netflix, Hotstar; generic ids and labels work in any other app.
- It learns: the id that worked in an app is saved and tried first next time.
- Hidden video controls: if the button is not visible, one tap on the player shows it, then it looks again.
- `FastPath`: "full screen karo", "like karo", "ad skip karo", "mute", "captions on" run with NO AI call. If it cannot find the control it hands over to the AI.
- New tool `app_action` for the AI, and `read_screen` now returns a `known` list (move -> node number) so the AI taps the right node.
- Safety unchanged: the tap goes through `click`, so allowed-apps list, send/pay/follow confirmations and daily caps still apply.

## Files
New: control/AppKnowledge.kt. Changed: UiController.kt, Tools.kt, FastPath.kt, AgentLoop.kt, SkillCatalog.kt.

Not compiled here (no Android SDK). Run ./gradlew assembleDebug. App view ids change between app versions, so test on your phone and add ids to `perApp` in AppKnowledge.kt.

# v22 - Songs that really play, and a brain that learns

## Songs
- "Pagal chalao" / "Pagal song laga do": plays on Spotify; "youtube pe Pagal chalao", "play Pagal on youtube": opens YouTube, waits for results and taps the first real video (skips ads and Shorts). If the YouTube app cannot be driven it falls back to YouTube Music.
- After Spotify starts, the app checks that sound really started; if not, it presses Spotify's play button.
- No app named: the phone uses the app you use most for that song (learned), Spotify at first.
- New: "wahi gaana phir se chalao" (replay), "mera favourite gaana chalao" / "kuch bhi chala do" (most played).

## Own brain (on the phone, no internet, learns from 1 example)
- `device/MusicBrain.kt`: remembers songs, app per song, play counts, and the real title read from the player, so a misheard name is fixed next time. Typo-tolerant match.
- `agent/LearnedRules.kt`: when the online AI turns a sentence into one safe action, the sentence becomes a pattern with a slot ("{} wala gaana laga de"). Next time it runs instantly with no AI call. Only safe tools are learned (songs, YouTube, open app, media keys, scroll, toggles, back, home). Never calls, messages or payments.
- A rule that fails twice is deleted. Saying "galat" right after removes the last learned rule / song title.
- "tune kya seekha" shows what it learned; "sab bhool jao" erases it.

Files: new device/MusicBrain.kt, device/SongPlayer.kt, agent/LearnedRules.kt. Changed: Tools.kt, UiController.kt, AppKnowledge.kt, FastPath.kt, AgentLoop.kt, AssistantViewModel.kt.
Needs: Accessibility on (YouTube tap, Spotify play button), Notification access on (title learning). Not compiled here.
