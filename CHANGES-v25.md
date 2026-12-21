# v25 - Places around you, a map inside the app, a planner for big jobs

## Nearby places (restaurants, schools, hospitals ...)
- New tool `nearby_places(kind, place, radius_m, limit)`. Data comes from OpenStreetMap (Overpass), so there is **no account and no API key**.
- Kinds: restaurant, cafe, school, college, hospital (clinics, doctors), pharmacy, atm (banks), petrol, market, hotel, temple (mandir, masjid, church, gurudwara), park, police. Hindi / Hinglish words work ("dawai", "aspatal", "dhaba", "mandir", "thana").
- Leave `place` empty and it searches around the phone's location; give a name ("Connaught Place Delhi", "Lucknow") and it searches there.
- Nearest first, with distance and direction ("350 m NE"), plus cuisine, opening hours and phone when OpenStreetMap has them. Quiet area: it widens the radius once, up to 5 km.
- Voice and typed shortcuts run with no AI call: "mere paas ke restaurant batao", "nearby school", "petrol pump near me", "school kahan hai". Longer sentences go to the AI, which can combine places, weather and web search.
- New tool `where_am_i` (street or locality and city, from the phone's location).

## Weather
- `weather` now answers in plain words (temperature, feels like, sky, humidity, wind, today and the next two days, rain chance) and adds one line of advice (umbrella, heat, cold). It used to hand raw numbers to the AI.
- Shortcuts: "mausam", "aaj ka mausam", "Lucknow ka mausam", "weather in Jaipur".

## Map tab (new, between Today and Tools)
- A real OpenStreetMap map inside the app (osmdroid): your position, the weather there, one chip per kind of place, an "another area or city" box, and pins.
- Tap a pin: name, distance, **Directions** (opens your maps app). "Ask Mevora to choose" sends the list to the brain, which picks the best three using the weather.
- The brain draws on the same map: any `nearby_places` call (chat, voice or Live) fills it with pins. New tool `show_map(place, kind)` brings the tab to the front ("map kholo", "show map").
- Tiles are cached in the app's cache folder; no storage permission. The first view needs internet.

## The brain
- New tool `task_plan` (create / add / done / undo / show / clear). For any job with 3 or more parts the AI first writes 3 to 10 steps, works through them, ticks each with a short note, and clears the plan at the end. The plan is stored on the phone, and an open plan is shown to the AI at the start of the next command, so a long job survives a long chat, a closed app or a provider switch.
- New prompt block "PLACES, MAP AND WEATHER" and "BIG JOBS": never ask for the city, run independent lookups (places, weather, web search) in the same step, check the weather before suggesting an outing, choose 3 best with a reason, ask only what only the owner can decide, all in one question.
- Background knowledge: the area the phone last placed the owner in is added to every command, as data (from a saved name: no GPS wake-up, no network). It is sent to the AI provider like the owner's saved notes. To stop that, switch off Skills > "Nearby places, map and location".
- `nearby_places` and `where_am_i` run in parallel with other read-only lookups; both are safe to repeat on another provider.
- Skills screen: two new switches, "Nearby places, map and location" and "Planner for big jobs".

## Files
New: agent/Places.kt, agent/MapState.kt, agent/TaskPlan.kt, ui/MapTab.kt, res/drawable/ic_nav_map.xml.
Changed: agent/Web.kt, agent/Tools.kt, agent/AgentLoop.kt, agent/FastPath.kt, agent/SkillCatalog.kt, agent/FailoverAgent.kt, visual/VisualState.kt, ui/MainTabs.kt, app/build.gradle.kts (osmdroid 6.1.20, version 5.7).

## Notes
- Not compiled here (no Android SDK, no network). The sentence rules and the kind matching were run separately on 20 and 21 sample inputs. Run `./gradlew assembleDebug` and send me the exact text of any red error.
- OpenStreetMap is volunteer data: some shops, schools and phone numbers are missing, more so in small towns. The AI is told to say so and try web search once.
- The OSM public tile server and Nominatim / Overpass are free with fair use. Fine for one person; for many users, host your own or use a paid tile provider.
- Android needs Location permission (already in Setup) and GPS or network location on.
