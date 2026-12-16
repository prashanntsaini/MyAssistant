# v8 — Skydive pace, and a quieter premium screen

Not compiled here (no Android SDK). If Android Studio shows a red error, send the exact line.

## Works like Skydive (as far as a phone allows)

- Live voice starts the first safe step while you are still talking. It stays silent while it taps and types. It speaks only for a missing detail, a blocker, or a result you asked to hear.
- While it is using another app the card shrinks to one line, "On your screen", plus a solid Stop. The screen stays visible.
- Voice and typing are the same conversation.
- A new frame of the screen is sent as soon as Android allows (about once a second). The extra wait on top of that is gone, and each frame is smaller so it arrives sooner.
- After a tap it looks again in about 280ms instead of 900ms. Safe apps only. Message and follow limits are unchanged.
- Empty answers no longer stop dead. "How was my mood?" with nothing logged asks you to pick Stormy, Cloudy, Okay, Good or Great. Same idea for budget, sleep, bills, classes, dates and warranty.
- Hinglish is told to sound spoken ("Aap kaise ho?"), not translated ("Kya help karoon aapki?").

## Looks calmer

- Glow is a state, not a rainbow strip. Listening is thin cyan, thinking is amber, speaking is a peach wave, an error is a thin red edge.
- The owner's words stay on their own line. The reply never covers them.
- "Talk or type" is not stacked under the answer. The type box shows only while listening. Stop is a red button, in the card and on the Live bar.
- Today opens with three numbers: Spend, Sleep, Mood. The rest is one line each, not seven empty cards.

Android still cannot stream the screen faster than about one picture a second, and it cannot draw on top of other apps the way Skydive draws on a Mac. Clicks, silence, interrupt and the small card are the part that matches.
