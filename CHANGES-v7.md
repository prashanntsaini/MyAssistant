# v7 changes (small, safe fixes on top of v6)
- **Hinglish replies are back**: screens stay English, but when you speak Hindi/Hinglish the reply (chat and Live voice) is Hindi in roman letters. English in, English out.
- **Remembers more**: chat memory raised from 30 exchanges / 16k characters to 60 exchanges / 40k characters, shared by all models.
Not yet compiled (no Android SDK here). If Android Studio shows a red error, send me the exact text.

## Speed pass
- **Parallel tools**: when the model asks for several read-only tools in one step (web_search, weather, world_time, recall) they now run at the same time. The prompt tells the model to send all its research searches together in one step. Deep answers need about half the round trips.
- **Search cache**: last 40 searches kept for 5 minutes (follow-up questions answer at once). Wikipedia part trimmed to 3 pages x 900 characters, so less text goes to the model.
- **Lighter history**: each request sends the last 4 exchanges in full and older ones shortened (`ChatHistory.forModel()`). Stored history is still 60 exchanges, nothing is forgotten, requests are just smaller.
