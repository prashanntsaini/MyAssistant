package com.myassistant.agent

import org.json.JSONArray
import org.json.JSONObject

/**
 * Simple commands run straight from rules, with no AI call: fast, free, and no request limit.
 * Anything it does not recognise returns null and goes to the AI. The confirmation questions
 * for calls are still asked by Tools, exactly as in the AI path.
 */
class FastPath(private val tools: Tools) {
    private val filler = Regex("^(?:please|plz|zara|bhai|yaar|ek baar)\\s+")
    private val joiner = Regex("(^|\\s)(aur|and|then|phir|fir|ke baad|और|फिर)(\\s|$)")
    private val channels = Regex("whatsapp|व्हाट्सएप|वाट्सएप|video|वीडियो|sms|message|मैसेज")

    private val open1 = Regex("^(?:open|launch)\\s+(.+)$")
    private val open2 = Regex("^(.+?)\\s+(?:kholo|khol do|khol de|khol dena|open karo|open kar do|open kar de|खोलो|खोल दो|खोल दे|खोलिए)$")

    private val callEnd = Regex("^(?:call\\s+(?:kaat do|kaato|kat do|end karo|band karo|cut karo)|end call|hang up|कॉल काट दो|फोन काट दो|फ़ोन काट दो)$")
    private val callAnswer = Regex("^(?:call\\s+(?:utha lo|utha do|uthao|receive karo|answer karo)|answer (?:the )?call|कॉल उठा लो|फोन उठा लो|फ़ोन उठा लो)$")
    private val call1 = Regex("^(.+?)\\s+(?:ko\\s+)?(?:phone|call|fone)\\s+(?:karo|kar do|kar de|lagao|laga do|laga de|kijiye)$")
    private val call2 = Regex("^(?:call|phone)\\s+(.+)$")
    private val call3 = Regex("^(.+?)\\s+को\\s+(?:फ़ोन|फोन|कॉल|call)\\s+(?:करो|कर दो|लगाओ|लगा दो|कीजिए)$")

    private val torch1 = Regex("^(?:turn |switch )?(on|off) (?:the )?(?:flash ?light|torch)$")
    private val torch2 = Regex("^(?:flash ?light|torch|टॉर्च|फ्लैशलाइट)(?: ko)? (on|off|chalu|band|चालू|बंद)(?: karo| kar do| करो| कर दो)?$")
    private val media1 = Regex("^(pause|resume|next|previous)(?: (?:music|song|gaana|video))?(?: karo| kar do)?$")
    private val media2 = Regex("^(?:music|gaana|song) (pause|play|next|previous)(?: karo| kar do)?$")
    /** "Ve Mahi song chala do", "gaana Pagal chalao", "play Pagal on spotify", "spotify par Pagal chala do". */
    private val songWords = "(?:song|songs|gaana|gana|gaane|gaan|music)"
    private val playVerbs = "(?:chala do|chala de|chala dijiye|chalao|chalado|play karo|play kar do|play kar de|baja do|bajao|laga do|lagao|sunao|sunana)"
    private val song1 = Regex("^(?:spotify\\s+(?:pe|par|me|mein)\\s+)?(.+?)\\s+$songWords\\s+(?:spotify\\s+(?:pe|par|me|mein)\\s+)?$playVerbs$")
    private val song2 = Regex("^(?:spotify\\s+(?:pe|par|me|mein)\\s+)?$songWords\\s+(.+?)\\s+$playVerbs$")
    private val song3 = Regex("^spotify\\s+(?:pe|par|me|mein)\\s+(.+?)\\s+$playVerbs$")
    private val song4 = Regex("^play\\s+(.+?)\\s+(?:song\\s+)?(?:on|in)\\s+spotify$")
    private val song5 = Regex("^play\\s+(.+?)\\s+$songWords$")
    private val song6 = Regex("^(.+?)\\s+$songWords$")
    private val playVideo = Regex("^(?:(?:ye |yeh |is |this )?video (?:play|chalao|chala do|play karo|play kar do|chalu karo)|play (?:the |this )?video|(?:ये |यह |इस )?वीडियो (?:प्ले करो|चलाओ|चला दो|चालू करो))$")
    private val scroll = Regex("^(?:(?:(\\d+) (?:baar|times|बार) )?(?:(neeche|niche|down|upar|oopar|up|नीचे|ऊपर) )?(?:scroll|स्क्रॉल|स्क्रोल)(?: (down|up|neeche|niche|upar|नीचे|ऊपर))?(?: (?:karo|kar do|करो|कर दो))?)$")
    private val upWords = setOf("up", "upar", "oopar", "ऊपर")
    private val onWords = setOf("on", "chalu", "चालू")

    /** "youtube pe Pagal chalao" plays the song (first result) instead of only searching. */
    private val ytPlay1 = Regex("^youtube\\s+(?:pe|par|me|mein|पर|में)\\s+(.+?)\\s+(?:chalao|chala do|chala de|play karo|play kar do|sunao|baja do|bajao|चलाओ|चला दो)$")
    private val ytPlay2 = Regex("^(.+?)\\s+youtube\\s+(?:pe|par|पर)\\s+(?:chalao|chala do|chala de|play karo|play kar do|sunao|baja do|bajao)$")
    private val ytPlay3 = Regex("^play\\s+(.+?)\\s+(?:on|in)\\s+youtube(?: music)?$")
    private val replaySong = Regex("^(?:(?:wahi|vahi|same|woh|wo) (?:gaana|song|gana)(?: phir se| dobara| again| fir se)?(?: chalao| chala do| play karo| bajao)?|(?:phir se|dobara|fir se) (?:chalao|chala do|bajao)|play (?:that|the same) song again|replay)$")
    private val favSong = Regex("^(?:(?:mera |my )?(?:favou?rite|pasandida|fav) (?:gaana|song|gana)(?: chalao| chala do| play karo| bajao| sunao)?|kuch bhi (?:chala do|chalao|bajao)|play my favou?rite(?: song)?)$")
    private val yt1 = Regex("^youtube\\s+(?:pe|par|me|mein|पर|में)\\s+(.+?)\\s+(?:search karo|search kar do|dhundo|dhoondo|chalao|sunao|सर्च करो|ढूंढो|चलाओ)$")
    private val yt2 = Regex("^(.+?)\\s+youtube\\s+(?:pe|par|पर)\\s+(?:search karo|search kar do|dhundo|dhoondo|chalao|sunao)$")
    private val yt3 = Regex("^youtube\\s+(?:search|पर सर्च)\\s+(.+)$")

    private val calc = Regex("^(?:(?:calculate|hisab karo)\\s+([0-9(].*)|([0-9(][0-9 .()+\\-*/^%x]*[+*/^x\\-][0-9 .()+\\-*/^%x]*[0-9)%])(?: kitna (?:hai|hota hai|hua))?)$")
    private val parkSave = Regex("^(?:parking yaad rakho|save parking|i parked at)\\s+(.+)$")
    private val parkFind = Regex("^(?:(?:meri )?(?:gaadi|bike|car) kahan (?:hai|khadi hai)|where did i park|where is my (?:car|bike))$")
    private val password = Regex("^(?:(?:ek )?(?:strong )?password (?:banao|bana do)|(?:generate|make) (?:a )?(?:strong )?password)$")
    private val worldClock = Regex("^(.+?) (?:me|mein) (?:kya time|kitne baje)(?: (?:hua|ho raha|hai|hue))?(?: hai| hain)?$")
    private val focusCmd = Regex("^(?:focus|study|padhai) (start|stop|shuru|band)(?: karo| kar do)?$")
    private val billList = Regex("^(?:mere )?bills? (?:batao|dikhao)$")

    private val sosCmd = Regex("^(?:sos(?: (?:chalao|flash|on))?|torch sos)$")
    private val thingSave = Regex("^(?:yaad rakho )?(?:meri |mera )?(.+?) maine (.+?) (?:me|mein|par|pe) (?:rakhi|rakha|rakhe) (?:hai|he)$")
    private val thingFind = Regex("^(?:meri |mera |mere )?(.+?) kahan (?:rakhi|rakha|rakhe) (?:hai|he)$")
    private val classes = Regex("^(aaj|kal) (?:ki|ka) (?:time ?table|classes)(?: batao| dikhao)?$")
    private val quiz = Regex("^(?:(?:flash ?card )?sawal pucho|quiz me)$")
    private val quizAnswer = Regex("^(?:(?:iska )?jawab batao|show answer)$")

    /** Places, weather and map (Mevora 25): plain sentences run with no AI call. Anything longer goes to the AI. */
    private val kindWord = "(restaurants?|restro|dhaba|cafes?|schools?|colleges?|hospitals?|clinics?|pharmacy|pharmacies|medical stores?|chemist|atms?|banks?|petrol pumps?|markets?|malls?|hotels?|mandir|temples?|masjid|parks?|police stations?|thana)"
    private val nearA = Regex("^(?:mere |meri )?(?:paas|pass|aas ?paas|nearby|near me|closest|nearest)(?: ke| ki| ka| mein| me| koi| ek)* $kindWord(?: (?:batao|dikhao|dhundo|dhoondo|search karo|kahan hai|hai kya|hai))?$")
    private val nearB = Regex("^(?:(?:find|show|search)(?: me)? )?(?:a |an |the )?$kindWord (?:near me|nearby|paas mein|paas me|aas ?paas|kahan hai|dhundo|dhoondo)$")
    private val weatherHere = Regex("^(?:(?:aaj )?(?:ka |ki )?(?:mausam|mosam|weather)(?: kaisa hai| kaisa rahega| kya hai| batao| kaisa| today| aaj| abhi)?|how(?:'s| is) the weather(?: today| now)?|what(?:'s| is) the weather(?: today| like)?)$")
    private val weatherPlace = Regex("^(?:(.+?) (?:ka|ki|me|mein) (?:mausam|mosam|weather)(?: kaisa hai| kaisa rahega| batao)?|weather (?:in|of|at) (.+))$")
    private val mapOpen = Regex("^(?:(?:map|naksha) (?:kholo|dikhao|khol do|open karo)|(?:open|show)(?: me)?(?: the| my)? map)$")
    private val whereAmI = Regex("^(?:where am i|(?:main|mai) kahan hoon?|mera location(?: batao)?|meri location(?: batao)?|my location)$")

    private val today = Regex("^(?:aaj ka haal(?: batao| sunao)?|today summary)$")
    private val help = Regex("^(?:tum kya (?:kya )?kar sakte ho|what can you do)$")
    private val emergency = Regex("^(?:sos bhejo|emergency (?:message |sms )?(?:bhejo|send karo))$")

    private val gameRules: List<Pair<Regex, (List<String>) -> Pair<String, JSONObject>>> = listOf(
        Regex("^(?:number guess(?:ing)? game|number wala game)(?: khelo| shuru karo)?$") to { g: List<String> -> "guess_game" to JSONObject() },
        Regex("^(?:mera )?guess (?:hai )?(\\d{1,3})$") to { g: List<String> -> "guess_game" to JSONObject().put("guess", g[1].toInt()) },
        Regex("^(?:mera )?(stone|paper|scissors|patthar|kagaz|kainchi)$") to { g: List<String> -> "rock_paper" to JSONObject().put("choice", g[1]) },
        Regex("^maths? (?:quiz|sawal)(?: pucho)?$") to { g: List<String> -> "maths_quiz" to JSONObject() },
        Regex("^(?:mera |my )?(?:jawab|answer) (?:is )?(\\d+)(?: hai)?$") to { g: List<String> -> "maths_quiz" to JSONObject().put("answer", g[1]) },
        Regex("^(?:ek )?paheli (?:pucho|sunao|bujhao)$") to { g: List<String> -> "riddle" to JSONObject() },
        Regex("^(?:paheli ka jawab(?: batao)?|riddle answer|(?:show|tell me) the riddle answer)$") to { g: List<String> -> "riddle" to JSONObject().put("reveal", true) },
        Regex("^(truth|dare)$") to { g: List<String> -> "truth_or_dare" to JSONObject().put("type", g[1]) },
        Regex("^(?:tambola (?:number|next)|next number)$") to { g: List<String> -> "tambola" to JSONObject() },
        Regex("^(?:tambola reset|naya tambola)$") to { g: List<String> -> "tambola" to JSONObject().put("reset", true) },
        Regex("^team banao (.+)$") to { g: List<String> -> "make_teams" to JSONObject().put("names", g[1]) },
        Regex("^(.+?) ko (\\d{1,4}) (?:points?|runs?)(?: do| jodo)?$") to { g: List<String> -> "scoreboard" to JSONObject().put("player", g[1]).put("points", g[2].toInt()) },
        Regex("^score (?:batao|dikhao)$") to { g: List<String> -> "scoreboard" to JSONObject() },
        Regex("^score reset(?: karo)?$") to { g: List<String> -> "scoreboard" to JSONObject().put("reset", true) },
        Regex("^(?:(?:mujhe )?motivate karo|motivation do)$") to { g: List<String> -> "motivation" to JSONObject() },
        Regex("^tongue twister(?: sunao)?$") to { g: List<String> -> "tongue_twister" to JSONObject() }
    )


    private val lifeRules: List<Pair<Regex, (List<String>) -> Pair<String, JSONObject>>> = listOf(
        Regex("^(?:aaj kitna kharch kar sakta hoon|safe to spend|aaj kitna kharcha kar sakta hoon|how much can i spend(?: today)?|what can i spend today)$") to { _: List<String> -> "life_safe_spend" to JSONObject() },
        Regex("^(?:subscriptions? (?:check karo|batao|audit)|audit my subscriptions)$") to { _: List<String> -> "life_subscription" to JSONObject() },
        Regex("^(?:kisse baat karni hai|who should i call|who should i talk to)$") to { _: List<String> -> "life_person" to JSONObject() },
        Regex("^(.+?) se baat (?:ho gayi|ho gai|kar li)$") to { g: List<String> -> "life_person" to JSONObject().put("name", g[1]).put("touched", true) },
        Regex("^(?:meri aadatein|my habits)$") to { _: List<String> -> "life_habit" to JSONObject() },
        Regex("^(?:aaj )?(.+?) (?:kar liya|kar li|done)$") to { g: List<String> -> "life_habit_done" to JSONObject().put("name", g[1]) },
        Regex("^(?:meri jeet batao|my wins|show my wins)$") to { _: List<String> -> "life_win" to JSONObject() },
        Regex("^(?:aaj ki jeet|win|meri jeet) (.+)$") to { g: List<String> -> "life_win" to JSONObject().put("text", g[1]) },
        Regex("^(?:gratitude jar se ek nikalo|gratitude jar|pull a memory from my gratitude jar|pull a gratitude memory)$") to { _: List<String> -> "life_gratitude" to JSONObject() },
        Regex("^(?:gratitude|shukriya|aaj main shukrguzar hoon) (.+)$") to { g: List<String> -> "life_gratitude" to JSONObject().put("text", g[1]) },
        Regex("^(?:mera mood kaisa raha|mood report|how was my mood(?: this week)?)$") to { _: List<String> -> "life_mood" to JSONObject().put("score", 0) },
        Regex("^(?:mera )?mood (\\d)$") to { g: List<String> -> "life_mood" to JSONObject().put("score", g[1].toInt()) },
        Regex("^(?:neend ka hisaab|sleep debt|how is my sleep debt)$") to { _: List<String> -> "life_sleep" to JSONObject().put("hours", 0) },
        Regex("^(?:main )?(\\d{1,2}(?:\\.\\d)?) (?:ghante|hours?) soya(?: tha)?$") to { g: List<String> -> "life_sleep" to JSONObject().put("hours", g[1].toDouble()) },
        Regex("^(?:meri )?energy (\\d)$") to { g: List<String> -> "life_energy" to JSONObject().put("level", g[1].toInt()) },
        Regex("^(?:meri )?peak (?:time|hour) batao$") to { _: List<String> -> "life_energy" to JSONObject().put("level", 0) },
        Regex("^(?:chinta|worry) (.+)$") to { g: List<String> -> "life_worry" to JSONObject().put("action", "add").put("text", g[1]) },
        Regex("^(?:meri )?wishlist (?:batao|dikhao)$") to { _: List<String> -> "life_wish" to JSONObject() }
    )

    private suspend fun smart(text: String, onAction: (String) -> Unit): String? {
        suspend fun run(tool: String, input: JSONObject = JSONObject()): String {
            val result = tools.execute(tool, input)
            onAction("$tool: ${if (result.ok) "done" else "failed"}")
            return result.message
        }
        quick(text) { tool, input -> run(tool, input) }?.let { return it }
        calc.matchEntire(text)?.let { m ->
            return run("calculate", JSONObject().put("expression", m.groupValues[1].ifEmpty { m.groupValues[2] }))
        }
        parkSave.matchEntire(text)?.let { return run("save_parking", JSONObject().put("spot", it.groupValues[1])) }
        if (parkFind.matches(text)) return run("find_parking")
        if (password.matches(text)) return run("make_password")
        worldClock.matchEntire(text)?.let { return run("world_time", JSONObject().put("place", it.groupValues[1])) }
        focusCmd.matchEntire(text)?.let {
            val action = if (it.groupValues[1] in setOf("start", "shuru")) "start" else "stop"
            return run("focus_session", JSONObject().put("action", action))
        }
        if (billList.matches(text)) return run("list_bills")
        for ((rule, make) in lifeRules) {
            val match = rule.matchEntire(text) ?: continue
            val (tool, input) = make(match.groupValues)
            if (tool == "life_habit_done") {
                // Only a habit the owner already tracks; anything else ("kaam kar liya") goes to the AI.
                val name = input.optString("name")
                if (tools.hasHabit(name)) return run("life_habit", JSONObject().put("name", name).put("done", true))
                continue
            }
            return run(tool, input)
        }
        for ((rule, make) in gameRules) {
            val match = rule.matchEntire(text) ?: continue
            val (tool, input) = make(match.groupValues)
            return run(tool, input)
        }
        nearA.matchEntire(text)?.let { return run("nearby_places", JSONObject().put("kind", it.groupValues[1]).put("limit", 5)) }
        nearB.matchEntire(text)?.let { return run("nearby_places", JSONObject().put("kind", it.groupValues[1]).put("limit", 5)) }
        if (weatherHere.matches(text)) return run("weather")
        weatherPlace.matchEntire(text)?.let {
            val place = (it.groupValues[1].ifEmpty { it.groupValues[2] }).trim()
            if (simpleName(place) && place !in setOf("aaj", "abhi", "kal", "aaj ka", "today")) return run("weather", JSONObject().put("place", place))
        }
        if (mapOpen.matches(text)) return run("show_map")
        if (whereAmI.matches(text)) return run("where_am_i")
        if (today.matches(text)) return run("today_summary")
        if (help.matches(text)) return run("feature_help")
        if (emergency.matches(text)) return run("emergency_message")
        if (sosCmd.matches(text)) return run("torch_sos")
        thingSave.matchEntire(text)?.let { return run("thing_place", JSONObject().put("name", it.groupValues[1]).put("place", it.groupValues[2])) }
        thingFind.matchEntire(text)?.let { return run("thing_place", JSONObject().put("name", it.groupValues[1])) }
        classes.matchEntire(text)?.let { return run("timetable", JSONObject().put("day", if (it.groupValues[1] == "kal") "tomorrow" else "today")) }
        if (quiz.matches(text)) return run("flashcard")
        if (quizAnswer.matches(text)) {
            val asked = tools.lastCard()
            if (asked.isNotEmpty()) return run("flashcard", JSONObject().put("question", asked))
        }
        return null
    }

    private var lastPlay: YtCommand.Play? = null

    /** Returns the spoken reply when the rules handled the command, otherwise null. */
    suspend fun tryHandle(raw: String, onAction: (String) -> Unit): String? {
        val text = normalize(raw)
        if (text.isEmpty()) return null
        tools.songAnswer(text)?.let { (song, app) ->
            val result = tools.execute("play_song", JSONObject().put("song", song).put("app", app))
            onAction("play_song: ${if (result.ok) "done" else "failed"}")
            return result.message
        }
        // YouTube buttons: tap only an exactly matching control, otherwise say so.
        com.myassistant.control.AppKnowledge.moveFor(text)?.takeIf { it.startsWith("yt_") || it == "reels" || it.endsWith("_short") }?.let { move ->
            val opening = move == "yt_shorts" || move == "yt_home" || move == "yt_subscriptions"
            if (opening) tools.execute("open_app", JSONObject().put("name", "YouTube"))
            var result = tools.execute("app_action", JSONObject().put("action", move))
            // The app may still be coming up: look again every 300 ms (up to 3 s) instead of one fixed 1.5 s wait.
            if (opening) for (attempt in 1..10) {
                if (result.ok) break
                kotlinx.coroutines.delay(300)
                result = tools.execute("app_action", JSONObject().put("action", move))
            }
            onAction("app_action $move: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("हो गया।", "Done.")
            else com.myassistant.data.Lang.pick("वो बटन पक्का नहीं मिला, इसलिए कुछ नहीं दबाया।", "I could not find that button for sure, so I tapped nothing.")
        }
        (YtCommand.parse(text) ?: lastPlay?.takeIf { YtCommand.isReplay(text) })?.let { cmd ->
            lastPlay = cmd
            val result = tools.execute("play_song", JSONObject().put("song", cmd.song).put("app", cmd.app))
            onAction("play_song: ${if (result.ok) "done" else "failed"}")
            if (!result.ok) return result.message
            val playing = com.myassistant.data.Lang.pick("${cmd.song} चला दिया।", "Playing ${cmd.song}.")
            if (!cmd.fullscreen) return playing
            // The video page needs a moment to load before its full screen button exists.
            var full = false
            for (attempt in 1..12) {
                kotlinx.coroutines.delay(500)
                full = tools.execute("app_action", JSONObject().put("action", "fullscreen")).ok
                if (full) break
            }
            onAction("app_action fullscreen: ${if (full) "done" else "failed"}")
            return if (full) playing else "$playing " + com.myassistant.data.Lang.pick("फुल स्क्रीन नहीं हो पाया।", "Full screen did not work.")
        }
        smart(text, onAction)?.let { return it }
        chatMessage(raw, onAction)?.let { return it }

        if (callEnd.matches(text)) return report(tools.execute("end_call", JSONObject()), "end_call", onAction, com.myassistant.data.Lang.pick("कॉल काट दी।", "Call ended."))
        if (callAnswer.matches(text)) return report(tools.execute("answer_call", JSONObject()), "answer_call", onAction, com.myassistant.data.Lang.pick("कॉल उठा ली।", "Call answered."))

        if (playVideo.matches(text)) {
            val result = tools.execute("play_screen_video", JSONObject())
            onAction("play_screen_video: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("वीडियो चला दिया।", "Playing the video.") else result.message
        }
        com.myassistant.control.AppKnowledge.moveFor(text)?.let { move ->
            val result = tools.execute("app_action", JSONObject().put("action", move))
            onAction("app_action $move: ${if (result.ok) "done" else "failed"}")
            // On a miss return null so the AI (which also knows app_action and read_screen) takes over.
            // On a miss say so; letting the AI try would mean guessing where the button is.
            return if (result.ok) com.myassistant.data.Lang.pick("हो गया।", "Done.")
            else com.myassistant.data.Lang.pick("वो बटन पक्का नहीं मिला।", "I could not find that button for sure.")
        }
        (ytPlay1.matchEntire(text) ?: ytPlay2.matchEntire(text) ?: ytPlay3.matchEntire(text))?.groupValues?.get(1)?.trim()?.let { query ->
            val app = if (text.contains("youtube music")) "youtube music" else "youtube"
            val result = tools.execute("play_song", JSONObject().put("song", query).put("app", app))
            onAction("play_song: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("$query चला दिया।", "Playing $query.") else result.message
        }
        if (replaySong.matches(text) || favSong.matches(text)) {
            val song = if (favSong.matches(text)) tools.music.favorite() else tools.music.last()
            if (song != null) {
                val result = tools.execute("play_song", JSONObject().put("song", song.title).put("app", song.app))
                onAction("play_song: ${if (result.ok) "done" else "failed"}")
                return if (result.ok) result.message else null
            }
            return null
        }
        songQuery(text)?.let { query ->
            // No app named: the phone plays it where the owner usually listens (learned), Spotify at first.
            val result = tools.execute("play_song", JSONObject().put("song", query).put("app", ""))
            onAction("play_song: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("$query चला दिया।", "Playing $query.") else result.message
        }
        scroll.matchEntire(text)?.let { match ->
            val (count, before, after) = match.destructured
            val direction = if (before in upWords || after in upWords) "up" else "down"
            val result = tools.execute("scroll_screen",
                JSONObject().put("direction", direction).put("times", count.toIntOrNull() ?: 1))
            onAction("scroll_screen: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("स्क्रॉल कर दिया।", "Scrolled.") else result.message
        }

        (torch1.matchEntire(text) ?: torch2.matchEntire(text))?.groupValues?.get(1)?.let { word ->
            val value = if (word in onWords) "on" else "off"
            val result = tools.execute("toggle_setting", JSONObject().put("setting", "flashlight").put("value", value))
            return report(result, "toggle_setting", onAction, com.myassistant.data.Lang.pick("टॉर्च $value कर दी।", "Flashlight turned $value."))
        }
        (media1.matchEntire(text) ?: media2.matchEntire(text))?.groupValues?.get(1)?.let { word ->
            val action = if (word == "resume") "play" else word
            val result = tools.execute("media_control", JSONObject().put("action", action))
            return report(result, "media_control", onAction, com.myassistant.data.Lang.pick("हो गया।", "Done."))
        }

        yt1.matchEntire(text)?.groupValues?.get(1)?.let { return youtube(it, onAction) }
        yt2.matchEntire(text)?.groupValues?.get(1)?.let { return youtube(it, onAction) }
        yt3.matchEntire(text)?.groupValues?.get(1)?.let { return youtube(it, onAction) }

        if (!channels.containsMatchIn(text)) {
            val name = call1.matchEntire(text)?.groupValues?.get(1)
                ?: call3.matchEntire(text)?.groupValues?.get(1)
                ?: call2.matchEntire(text)?.groupValues?.get(1)
            if (name != null && simpleName(name)) return call(name, onAction)
        }

        val app = open1.matchEntire(text)?.groupValues?.get(1) ?: open2.matchEntire(text)?.groupValues?.get(1)
        if (app != null && simpleName(app)) return openApp(app, onAction)
        return null
    }


    // ---- "Deepanshu ko Instagram par message bhej: bhai kya kar raha hai" ----
    // Parsed here with no AI call; the person comes from Settings > Contacts, so the whole thing is one tool call.

    private val chatApp = "(instagram|insta|ig|इंस्टाग्राम|इंस्टा|whatsapp|whats app|wa|व्हाट्सएप|वाट्सएप|telegram|tg|टेलीग्राम)"
    private val chatKo = "(?:ko|को|ke liye)"
    private val chatPar = "(?:par|pe|pr|पर|me|mein|में|se|से|pe)"
    /** Words that may sit between the app and the message itself ("par message send karo ki ..."). */
    private val chatLeadWord = "(?:$chatPar|ek|message|msg|dm|text|massage|मैसेज|send|bhej\\w*|bhjo|भेज\\w*|karo|kar|kardo|kro|krdo|kr|कर|करो|likh\\w*|bol\\w*|bata\\w*|do|de|dena|दो|दे)"
    private val chatLeadOnly = Regex("^(?:$chatLeadWord(?:\\s+|$))*$", RegexOption.IGNORE_CASE)
    private val chatLeadStart = Regex("^(?:$chatLeadWord(?:\\s+|$))*", RegexOption.IGNORE_CASE)
    private val chatVerbSeen = Regex("(?i)message|msg|dm|text|massage|मैसेज|send|bhej|भेज|likh|bol|bata|kar|kr|कर")
    private val chatDelim = Regex("^(.*?)\\s*(?::|\\bki\\b|\\bke liye\\b|\\bsaying\\b)\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val chatA = Regex("^(?:please\\s+|plz\\s+|zara\\s+)?(.+?)\\s+$chatKo\\s+$chatApp(?=\\s|$)(.*)$", RegexOption.IGNORE_CASE)
    private val chatB = Regex("^$chatApp\\s+$chatPar\\s+(.+?)\\s+$chatKo(?=\\s|$)(.*)$", RegexOption.IGNORE_CASE)
    private val chatC = Regex("^(?:send|text|dm|message)\\s+(?:a\\s+message\\s+)?[\"'“]?(.+?)[\"'”]?\\s+to\\s+(.+?)\\s+(?:on|via|using)\\s+$chatApp$", RegexOption.IGNORE_CASE)
    private val chatD = Regex("^(?:send|text|dm|message)\\s+(.+?)\\s+(?:on|via|using)\\s+$chatApp\\s*(?::|saying|that says)\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val notAMessage = Regex("^(?:(?:par|pe|me|mein)\\s+)?(?:call|phone|video|voice|status|story|follow|unfollow|block|profile|open|khol)\\b", RegexOption.IGNORE_CASE)

    private fun chatAppName(word: String): String = when (word.lowercase()) {
        "instagram", "insta", "ig", "इंस्टाग्राम", "इंस्टा" -> "instagram"
        "telegram", "tg", "टेलीग्राम" -> "telegram"
        else -> "whatsapp"
    }

    /** What follows the app word: lead words, then the message. Null when it does not read like "send a message". */
    private fun chatText(rest: String): String? {
        val tail = rest.trim()
        if (tail.isEmpty() || notAMessage.containsMatchIn(tail)) return null
        chatDelim.matchEntire(tail)?.let { m ->
            val lead = m.groupValues[1].trim()
            val explicit = tail.contains(':')
            if (chatLeadOnly.matches(lead) && (lead.isNotEmpty() || explicit)) return m.groupValues[2].trim().ifEmpty { null }
        }
        val lead = chatLeadStart.find(tail)?.value.orEmpty()
        val message = tail.substring(lead.length).trim()
        if (lead.isBlank() || message.isEmpty() || !chatVerbSeen.containsMatchIn(lead)) return null
        return message
    }

    private suspend fun chatMessage(raw: String, onAction: (String) -> Unit): String? {
        val line = raw.trim().replace(Regex("\\s+"), " ")
        if (line.length > 400) return null
        var app: String? = null
        var who: String? = null
        var text: String? = null
        chatC.matchEntire(line)?.let { m -> text = m.groupValues[1]; who = m.groupValues[2]; app = chatAppName(m.groupValues[3]) }
        if (app == null) chatD.matchEntire(line)?.let { m ->
            who = m.groupValues[1]; app = chatAppName(m.groupValues[2]); text = m.groupValues[3]
        }
        if (app == null) chatA.matchEntire(line)?.let { m ->
            text = chatText(m.groupValues[3])
            if (text != null) { who = m.groupValues[1]; app = chatAppName(m.groupValues[2]) }
        }
        if (app == null) chatB.matchEntire(line)?.let { m ->
            text = chatText(m.groupValues[3])
            if (text != null) { who = m.groupValues[2]; app = chatAppName(m.groupValues[1]) }
        }
        val chat = app ?: return null
        val person = who?.trim()?.trim('"', '\'')?.takeIf { it.isNotEmpty() && simpleName(it) } ?: return null
        val message = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // "send message to X on instagram" names no message yet: the AI asks what to write.
        if (message.lowercase() in setOf("message", "msg", "a message", "dm", "text", "a text", "mesage")) return null
        val result = tools.execute("message_contact", JSONObject().put("app", chat).put("name", person).put("text", message))
        onAction("message_contact: ${if (result.ok) "done" else "failed"}")
        val shown = person.replaceFirstChar { it.uppercase() }
        val appLabel = chat.replaceFirstChar { it.uppercase() }
        return when {
            result.ok -> com.myassistant.data.Lang.pick("$shown को $appLabel पर भेज दिया।", "Sent to $shown on $appLabel.")
            result.message.contains("did not confirm") -> com.myassistant.data.Lang.pick("ठीक है, नहीं भेजा।", "Okay, I did not send it.")
            else -> result.message
        }
    }

    // ---- quick tasks: alarm, timer, reminder, volume, switches, lists, spending, water ----
    // Everything here is anchored or short, so a long sentence still goes to the AI.

    private val numWord = "(\\d+(?:\\.\\d+)?|aadha|adha|half|dedh|ek|do|teen|char|paanch|panch|chhe|saat|aath|nau|das|pandrah|bees|tees|chalis)"
    private val unitWord = "(ghante|ghanta|ghantey|hours?|hrs?|घंटे|घंटा|minutes?|mins?|मिनट|seconds?|secs?|सेकंड)"
    private val durRe = Regex("$numWord\\s*$unitWord")
    private val relWord = Regex("(?:^|\\s)(?:baad|bad|mein|me|in|after|बाद|में)(?:\\s|$)")
    private val numValues = mapOf(
        "aadha" to 0.5, "adha" to 0.5, "half" to 0.5, "dedh" to 1.5, "ek" to 1.0, "do" to 2.0, "teen" to 3.0, "char" to 4.0,
        "paanch" to 5.0, "panch" to 5.0, "chhe" to 6.0, "saat" to 7.0, "aath" to 8.0, "nau" to 9.0, "das" to 10.0,
        "pandrah" to 15.0, "bees" to 20.0, "tees" to 30.0, "chalis" to 40.0
    )
    private val cancelWords = Regex("cancel|hata|delete|band|off|रद्द|हटा|batao|kab|kya|list|dikhao")
    private val alarmWord = Regex("alarm|अलार्म")
    private val timerWord = Regex("timer|टाइमर")
    private val remindWord = Regex("yaad dila|remind|याद दिला")
    private val clockRe = Regex("(?<![\\d.])(\\d{1,2})(?:[:.](\\d{2}))?\\s*(?:am|pm|a\\.m\\.|p\\.m\\.|baje|बजे)?(?![\\d])")
    private val everyDay = Regex("roz|daily|har din|everyday|every day|रोज|हर दिन")
    private val weekdays = Regex("weekdays|somvar se shukravar|office wale din")
    private val amWord = Regex("\\bam\\b|a\\.m\\.|subah|savere|morning|सुबह")
    private val nightWord = Regex("raat|night|रात")
    private val pmWord = Regex("\\bpm\\b|p\\.m\\.|shaam|sham|evening|dopahar|afternoon|शाम|दोपहर")

    private val volumeCmd = Regex("^(?:volume|awaaz|awaz|आवाज़|आवाज|वॉल्यूम)(?: ko)? (full|max|mute|up|down|badhao|zyada karo|zyada kar do|kam karo|kam kar do|band karo|band kar do|\\d{1,3})(?: karo| kar do| percent|%)?$")
    private val brightCmd = Regex("^(?:brightness|roshni|ब्राइटनेस)(?: ko)? (full|max|min|up|down|badhao|zyada karo|zyada kar do|kam karo|kam kar do|\\d{1,3})(?: karo| kar do| percent|%)?$")
    private val switchCmd1 = Regex("^(wifi|wi-fi|bluetooth|dnd|do not disturb) (on|off|chalu|band)(?: karo| kar do)?$")
    private val switchCmd2 = Regex("^(?:turn |switch )(on|off) (?:the )?(wifi|wi-fi|bluetooth|dnd|do not disturb)$")
    private val listAdd1 = Regex("^(?:(shopping|todo|to do|to-do|grocery) list (?:me|mein|में)) (.+?) (?:add karo|add kar do|jodo|jod do|daalo|daal do|likh do|add)$")
    private val listAdd2 = Regex("^(.+?) (?:ko )?(shopping|todo|to do|to-do|grocery) list (?:me|mein|में) (?:add karo|add kar do|jodo|jod do|daalo|daal do|likh do|add)$")
    private val listAdd3 = Regex("^add (.+?) to (?:my |the )?(shopping|todo|to do|to-do|grocery) list$")
    private val spend1 = Regex("^(.+?) (?:pe|par|mein|me) (\\d+(?:\\.\\d+)?) ?(?:rupaye|rupees|rs|rupay)? ?(?:kharch kiye|kharch kiya|kharch hue|kharch ho gaye|kharcha hua|kharcha kiya)$")
    private val spend2 = Regex("^(\\d+(?:\\.\\d+)?) (?:rupaye|rupees|rs|rupay) (?:ka |ki |ke )?(.+?) (?:kharch kiye|kharch kiya|kharch hue|kharcha hua|kharcha kiya|le liya|liya)$")
    private val spend3 = Regex("^spent (?:rs |₹)?(\\d+(?:\\.\\d+)?) (?:rupees )?(?:on|for) (.+)$")
    private val waterCmd = Regex("^(?:maine )?$numWord glass(?:es)? (?:paani|pani|water)(?: piya| pi liya| pi li| piye)?(?: hai)?$")
    private val remind1 = Regex("^(?:mujhe )?$numWord\\s*$unitWord (?:baad|bad|mein|me) (.+?) (?:yaad dila(?:na|o|do)?|remind(?: me)?)(?: karna| karo| kar do)?$")
    private val remind2 = Regex("^remind me (?:in|after) $numWord\\s*$unitWord(?: to)? (.+)$")
    private val remind3 = Regex("^(.+?) (?:ke liye )?$numWord\\s*$unitWord (?:baad|bad|mein|me) (?:yaad dila(?:na|o|do)?|remind(?: me)?)$")

    private fun numberOf(word: String): Double? = word.toDoubleOrNull() ?: numValues[word]

    private fun secondsOf(num: String, unit: String): Int? {
        val n = numberOf(num) ?: return null
        val factor = when {
            unit.startsWith("g") || unit.startsWith("h") || unit.startsWith("घ") -> 3600
            unit.startsWith("m") || unit.startsWith("मि") -> 60
            else -> 1
        }
        return (n * factor).toInt().takeIf { it in 1..86_400 }
    }

    private fun durationIn(text: String): Int? {
        val m = durRe.find(text) ?: return null
        return secondsOf(m.groupValues[1], m.groupValues[2])
    }

    private fun levelWord(word: String): String = when (word) {
        "full", "max" -> "max"
        "min" -> "min"
        "mute", "band karo", "band kar do" -> "mute"
        "up", "badhao", "zyada karo", "zyada kar do" -> "up"
        "down", "kam karo", "kam kar do" -> "down"
        else -> word
    }

    /** The clock time the owner meant, as hour and minute. With no morning or evening word it picks the next one that comes. */
    private fun clockOf(text: String): Pair<Int, Int>? {
        val m = clockRe.find(text) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (h > 23 || min > 59) return null
        if (h == 0 || h >= 13) return h to min
        val twelve = h % 12
        val am = amWord.containsMatchIn(text)
        val night = nightWord.containsMatchIn(text)
        val pm = pmWord.containsMatchIn(text)
        return when {
            am -> twelve to min
            night -> (if (h in 6..11) h + 12 else twelve) to min
            pm -> (twelve + 12) to min
            else -> {
                val now = java.util.Calendar.getInstance()
                val nowMin = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
                val morning = twelve * 60 + min
                val evening = (twelve + 12) * 60 + min
                val wait1 = (morning - nowMin + 1440) % 1440
                val wait2 = (evening - nowMin + 1440) % 1440
                (if (wait1 <= wait2) twelve else twelve + 12) to min
            }
        }
    }

    private suspend fun quick(text: String, run: suspend (String, JSONObject) -> String): String? {
        val short = text.length <= 70 && text.split(" ").size <= 12 && !joiner.containsMatchIn(text)

        if (short && alarmWord.containsMatchIn(text) && !cancelWords.containsMatchIn(text)) {
            val relative = durationIn(text)
            val moment = if (relative != null && relWord.containsMatchIn(text)) {
                val at = java.util.Calendar.getInstance().apply { add(java.util.Calendar.SECOND, relative) }
                at.get(java.util.Calendar.HOUR_OF_DAY) to at.get(java.util.Calendar.MINUTE)
            } else if (relative == null) clockOf(text) else null
            if (moment != null) {
                val days = when {
                    everyDay.containsMatchIn(text) -> "daily"
                    weekdays.containsMatchIn(text) -> "weekdays"
                    else -> ""
                }
                return run("set_alarm", JSONObject().put("hour", moment.first).put("minute", moment.second).put("days", days))
            }
        }
        if (short && timerWord.containsMatchIn(text) && !cancelWords.containsMatchIn(text)) {
            val seconds = durationIn(text)
            if (seconds != null) return run("set_timer", JSONObject().put("seconds", seconds))
        }
        if (short && remindWord.containsMatchIn(text)) {
            var what: String? = null
            var seconds: Int? = null
            remind1.matchEntire(text)?.let { seconds = secondsOf(it.groupValues[1], it.groupValues[2]); what = it.groupValues[3] }
            if (what == null) remind2.matchEntire(text)?.let { seconds = secondsOf(it.groupValues[1], it.groupValues[2]); what = it.groupValues[3] }
            if (what == null) remind3.matchEntire(text)?.let { seconds = secondsOf(it.groupValues[2], it.groupValues[3]); what = it.groupValues[1] }
            val label = what?.trim().orEmpty()
            val secs = seconds
            if (label.isNotEmpty() && secs != null) {
                return run("create_reminder", JSONObject().put("text", label).put("in_minutes", maxOf(1, (secs + 59) / 60)))
            }
        }

        volumeCmd.matchEntire(text)?.let {
            return run("toggle_setting", JSONObject().put("setting", "volume").put("value", levelWord(it.groupValues[1])))
        }
        brightCmd.matchEntire(text)?.let {
            return run("toggle_setting", JSONObject().put("setting", "brightness").put("value", levelWord(it.groupValues[1])))
        }
        fun switchName(raw: String) = when (raw) {
            "wi-fi" -> "wifi"
            "do not disturb" -> "dnd"
            else -> raw
        }
        switchCmd1.matchEntire(text)?.let {
            val value = if (it.groupValues[2] in onWords) "on" else "off"
            return run("toggle_setting", JSONObject().put("setting", switchName(it.groupValues[1])).put("value", value))
        }
        switchCmd2.matchEntire(text)?.let {
            return run("toggle_setting", JSONObject().put("setting", switchName(it.groupValues[2])).put("value", it.groupValues[1]))
        }

        fun listName(raw: String) = if (raw == "shopping" || raw == "grocery") "shopping" else "todo"
        listAdd1.matchEntire(text)?.let { return run("add_list_item", JSONObject().put("list", listName(it.groupValues[1])).put("item", it.groupValues[2])) }
        listAdd2.matchEntire(text)?.let { return run("add_list_item", JSONObject().put("list", listName(it.groupValues[2])).put("item", it.groupValues[1])) }
        listAdd3.matchEntire(text)?.let { return run("add_list_item", JSONObject().put("list", listName(it.groupValues[2])).put("item", it.groupValues[1])) }

        spend1.matchEntire(text)?.let { return run("add_expense", JSONObject().put("amount", it.groupValues[2].toDouble()).put("what", it.groupValues[1])) }
        spend2.matchEntire(text)?.let { return run("add_expense", JSONObject().put("amount", it.groupValues[1].toDouble()).put("what", it.groupValues[2])) }
        spend3.matchEntire(text)?.let { return run("add_expense", JSONObject().put("amount", it.groupValues[1].toDouble()).put("what", it.groupValues[2])) }
        waterCmd.matchEntire(text)?.let { m ->
            val glasses = numberOf(m.groupValues[1])?.toInt()
            if (glasses != null && glasses in 1..20) return run("water_log", JSONObject().put("glasses", glasses))
        }
        return null
    }

    private fun normalize(raw: String): String {
        // Known mistypings and mishearings first (krdo = kar do, nhi = nahi), so the rules below still match.
        var t = com.myassistant.data.Dictionary.canon(raw).lowercase().trim().trimEnd('.', '!', '?', '।', ',').replace(Regex("\\s+"), " ")
        while (true) {
            val stripped = filler.replace(t, "")
            if (stripped == t) break
            t = stripped
        }
        return t
    }

    /** One short name only: a longer sentence is a different kind of command, which the AI should handle. */
    private fun simpleName(text: String) = text.length <= 40 && text.split(" ").size <= 4 && !joiner.containsMatchIn(text)

    /** The song or artist asked for, or null when this is not a "play a song" sentence. */
    private fun songQuery(text: String): String? {
        if (text.contains("youtube") || text.contains("video")) return null
        val name = (song3.matchEntire(text) ?: song1.matchEntire(text) ?: song2.matchEntire(text)
            ?: song4.matchEntire(text) ?: song5.matchEntire(text) ?: song6.matchEntire(text))?.groupValues?.get(1)?.trim() ?: return null
        val generic = setOf("a", "the", "koi", "ek", "ye", "yeh", "wo", "woh", "new", "old", "any", "sad", "next", "previous", "pehla", "agla", "pichla", "ye wala", "yeh wala", "is", "us", "mera", "tera", "kaunsa", "kon sa", "konsa", "pause", "resume", "stop", "play", "band", "volume", "gaana", "song", "music")
        if (name in generic || name.split(" ").first() in generic) return null
        return name.takeIf { it.isNotEmpty() && it.split(" ").size <= 8 }
    }

    private fun report(result: com.myassistant.actions.ActionResult, name: String, onAction: (String) -> Unit, ok: String): String? {
        onAction("$name: ${if (result.ok) "done" else "failed"}")
        return if (result.ok) ok else null
    }

    private suspend fun youtube(query: String, onAction: (String) -> Unit): String? {
        val result = tools.execute("youtube_search", JSONObject().put("query", query))
        return report(result, "youtube_search", onAction, com.myassistant.data.Lang.pick("YouTube पर $query ढूँढ रहा हूँ।", "Searching YouTube for $query."))
    }

    private suspend fun openApp(name: String, onAction: (String) -> Unit): String? {
        val result = tools.execute("open_app", JSONObject().put("name", name))
        onAction("open_app: ${if (result.ok) "done" else "failed"}")
        return when {
            result.ok -> com.myassistant.data.Lang.pick("हो गया।", "Done.")
            result.message.startsWith("Not opened") -> com.myassistant.data.Lang.pick("पहले Mevora को स्क्रीन पर लाओ, फिर बोलो।", "Bring Mevora to the screen first, then say this.")
            else -> null
        }
    }

    private suspend fun call(name: String, onAction: (String) -> Unit): String? {
        val found = tools.execute("search_contact", JSONObject().put("query", name))
        onAction("search_contact: ${if (found.ok) "done" else "failed"}")
        if (!found.ok) return null
        val matches = runCatching { JSONArray(found.message) }.getOrNull() ?: return null
        // Several contacts or several numbers: let the AI ask which one.
        if (matches.length() != 1) return null
        val contact = matches.getJSONObject(0)
        val numbers = contact.getJSONArray("numbers")
        if (numbers.length() != 1) return null
        val number = numbers.getJSONObject(0).getString("number")
        val result = tools.execute("phone_call", JSONObject().put("number", number))
        onAction("phone_call: ${if (result.ok) "done" else "failed"}")
        return when {
            result.ok -> com.myassistant.data.Lang.pick("${contact.getString("name")} को कॉल लगा रहा हूँ।", "Calling ${contact.getString("name")}.")
            result.message.contains("did not confirm") -> com.myassistant.data.Lang.pick("ठीक है, कॉल नहीं किया।", "Okay, I did not call.")
            else -> "Call nahi lag payi. ${result.message}"
        }
    }
}
