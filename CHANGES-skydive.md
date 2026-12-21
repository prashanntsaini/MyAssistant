# Skydive-style changes (v5)

- Hindi voice, Hinglish on screen: Lang.detect now always Hindi, prompts ask for Devanagari (voice), app converts to Hinglish (Lang.roman).
- Silent while controlling apps: no narration; speaks only for a missing detail, a blocker, or a result the owner must hear.
- Empty reply after app control = no speech (AssistantViewModel.say skips speaking).
- Act at once and chain steps until done: WORKING_STYLE in AgentLoop.kt (shared by Claude, OpenAI/Gemini loops and Live mode). MAX_STEPS 40 -> 60.
- Live mode: screen share ON by default, a frame every 450 ms (was 1200), faster end-of-speech (380 ms), new LIVE VOICE MODE prompt.

# Public deploy (v5-public)
- Server: POST /signup (free token per phone, off unless PUBLIC_SIGNUP=on), GLOBAL_DAILY_LIMIT, /privacy and /terms pages, test-signup.js, Dockerfile, .env.example.
- App: AutoSignup (first start gets a free token), release signing from env, version 4.0 (code 40).
- CI: server tests first; tag v* builds a signed release APK and fails without signing secrets.
- DEPLOY.md: step by step guide.

# Bug fixes and clean-up
- Settings save no longer overwrites the auto-made token with an old blank value (SettingsScreen).
- Signup cap now counts only NEW phones per network address, default 30 (shared mobile IPs no longer block real users).
- Removed dead code: ReplyLanguage (saved, then overwritten on read), Lang.detect and its unused regex.
