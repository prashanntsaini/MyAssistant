# v20 - Speed control, faster AI, performance mode, reply settings

## Why answers were slow
Every question forced at least two web searches and a 200+ word answer, and one slow model could hold a request for 3 minutes.

## Speed (Settings > Speed)
- Response speed: Turbo / Balanced / Deep. Turbo (new default) answers at once, searches only for today's facts, 1 to 4 sentences. Deep keeps the old research-first behaviour.
- One-tap profiles: Fastest, Everyday, Thorough.
- Turbo asks the model that has been fastest so far first (learns from real timings, a timed-out model is moved down). Balanced and Deep keep your model order.
- Each request has a time limit (Turbo 20 s, Balanced 35 s, Deep 90 s) before the next model is tried. Before: 180 s.
- Google models get a "thinking level" (low in Turbo); if a model rejects it the request is repeated without it.
- Fewer past chats are sent in Turbo (6) and Balanced (10); safety cap on answer length.
- Get ready early: wakes the Render server (a sleeping free server is the biggest first-answer delay) and loads the phone's own AI at app start, when you tap the mic and when you send.
- Speaking speed presets (0.75x to 2x) plus the slider. Typing speed gets "Instant". Action speed gets "Turbo".
- Quick tasks switch repeated here for convenience.

## Phone's own AI (Mevora Nano)
- Loaded in the background at start (not on phones with little memory), so the first answer does not wait for the model to load.
- Smaller memory window in Turbo (896 tokens) and short answers (2 to 4 sentences), which cuts writing time.

## Performance mode (Settings > Speed > Visual effects)
- Auto / Full effects / Lite. Auto switches blur and rise-in animations off on phones under about 3 GB memory or flagged low-RAM, so older phones stay smooth. Typing animation is drawn in bigger steps in Lite.

## Replies (Settings > Replies)
- Reply language: Auto, Hinglish, English, Hindi (Devanagari).
- Reply length: Short, Normal, Detailed.
- Emojis on/off.
- Read replies aloud: Always, Only after I speak (typed messages answered silently), Never. Silent replies also finish sooner, so hands-free continues faster.

## Files
New: data/Perf.kt. Changed: SettingsStore.kt, AgentLoop.kt (prompt), OpenAiAgentLoop.kt, OpenAiClient.kt, FailoverAgent.kt, ChatHistory.kt, OnDeviceBrain.kt, AssistantViewModel.kt, SettingsScreen.kt, DevPrefs.kt, DevOptions.kt, GlassBlur.kt, Motion.kt, HomeScreen.kt, AssistantVisual.kt, App.kt, app/build.gradle.kts (version 5.6 / 56).

Not compiled here (no Android SDK in the workspace): run ./gradlew assembleDebug before pushing.
Not done: streaming replies (words appearing while the AI writes). The server and client both reject streaming today, so it is the next big step.
