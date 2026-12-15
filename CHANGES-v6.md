# v6 changes (English, deep research, live status animation)

- **English everywhere**: `Lang.hindi = false`, system prompt, live voice prompt, fallbacks ("Done."), default speech locale `en-IN`.
  To bring Hindi back, set `Lang.hindi = true` and restore the old LANGUAGE block in `AgentLoop.systemPrompt`.
- **Deep answers**: every normal question is researched first (at least two `web_search` calls) and answered in 200+ words.
  Phone actions, greetings and yes/no stay short. Effort raised from `low` to `medium`.
- **Confirm before big decisions**: prompt rule added on top of the existing app-side yes/no dialogs
  (calls, messages, payments, installs...).
- **Faster, richer search** (`Web.kt`): Wikipedia + DuckDuckGo snippets + news run in parallel, with timeouts.
  Wikipedia results now sorted by relevance (they came back in random order before).
- **Animated status** (`ui/Activity.kt`): Thinking -> Searching the web -> Reading sources and learning -> Writing your answer,
  with wave dots, a sweeping light bar and glowing stage markers.
- Silent screen control is unchanged (`WORKING_STYLE`).

## UI redesign ("Aurora")
- `ui/Theme.kt`: new colour system. Midnight-navy dark mode and soft lavender light mode with one blue-violet-pink accent
  (before: plain black and white).
- `ui/Brand.kt` (new): accent gradient and `AssistantOrb`, a glowing sphere that turns and breathes while the assistant works.
- `ui/HomeScreen.kt`:
  - Your messages are gradient bubbles; replies start with the orb and have more breathing room.
  - Welcome screen: big orb, gradient greeting, suggestion cards.
  - Input bar: rounded and raised, multi-line (up to 5 lines), gradient send button, "Ask anything..." hint.
  - Code blocks get a language header and a border; the screen has a soft gradient background.
