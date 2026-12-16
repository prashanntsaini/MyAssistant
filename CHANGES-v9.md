# v9: quick tasks in the background, faster Live start

Not compiled here (no Android SDK). If Android Studio shows a red error, send the exact line.

## What the two videos showed
- Live sat on "Connecting..." for ten seconds or more. The microphone started first and the connection only opened after it.
- "Set an alarm", "5 minute timer", "remind me" all went to the AI, so each took seconds and used a request.
- No setting to control any of this.
- The Skydive video: model, network and client work at the same time, small things finish silently, and it asks only when something is truly unclear ("Which Andrew?").

## Changes
- **Live starts faster**: the connection opens at the same time as the microphone. Audio is held until the server says ready.
- **Quick tasks run at once, no AI call** (typed or spoken in normal chat), in English or Hinglish:
  - alarm: "subah 6 baje alarm lagao", "set alarm for 7:30", "10 minute baad alarm", "roz 6 baje alarm". With no morning or evening word it picks the next time that comes.
  - timer: "5 minute ka timer", "aadha ghanta timer lagao"
  - reminder: "10 minute baad chai band karna yaad dilana", "remind me in 20 minutes to call"
  - volume, brightness, Wi-Fi, Bluetooth, Do not disturb: "volume 40", "brightness full", "wifi off karo"
  - lists: "shopping list mein doodh add karo", "add eggs to my shopping list"
  - spending and water: "chai pe 20 rupaye kharch kiye", "spent 200 on petrol", "2 glass paani piya"
  - Anything longer or unclear still goes to the AI.
- **Settings > Screen control**: two new switches. "Quick tasks" turns the instant rules on or off. "Quiet quick tasks" shows the confirmation on screen and does not speak it.
- **Live prompt**: small jobs use their own tool in the background, with at most two or three words after, or silence.
