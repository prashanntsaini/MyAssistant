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
    private val playVideo = Regex("^(?:(?:ye |yeh |is |this )?video (?:play|chalao|chala do|play karo|play kar do|chalu karo)|play (?:the |this )?video|(?:ये |यह |इस )?वीडियो (?:प्ले करो|चलाओ|चला दो|चालू करो))$")
    private val scroll = Regex("^(?:(?:(\\d+) (?:baar|times|बार) )?(?:(neeche|niche|down|upar|oopar|up|नीचे|ऊपर) )?(?:scroll|स्क्रॉल|स्क्रोल)(?: (down|up|neeche|niche|upar|नीचे|ऊपर))?(?: (?:karo|kar do|करो|कर दो))?)$")
    private val upWords = setOf("up", "upar", "oopar", "ऊपर")
    private val onWords = setOf("on", "chalu", "चालू")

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

    /** Returns the spoken reply when the rules handled the command, otherwise null. */
    suspend fun tryHandle(raw: String, onAction: (String) -> Unit): String? {
        val text = normalize(raw)
        if (text.isEmpty()) return null
        smart(text, onAction)?.let { return it }

        if (callEnd.matches(text)) return report(tools.execute("end_call", JSONObject()), "end_call", onAction, com.myassistant.data.Lang.pick("कॉल काट दी।", "Call ended."))
        if (callAnswer.matches(text)) return report(tools.execute("answer_call", JSONObject()), "answer_call", onAction, com.myassistant.data.Lang.pick("कॉल उठा ली।", "Call answered."))

        if (playVideo.matches(text)) {
            val result = tools.execute("play_screen_video", JSONObject())
            onAction("play_screen_video: ${if (result.ok) "done" else "failed"}")
            return if (result.ok) com.myassistant.data.Lang.pick("वीडियो चला दिया।", "Playing the video.") else result.message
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

    private fun normalize(raw: String): String {
        var t = raw.lowercase().trim().trimEnd('.', '!', '?', '।', ',').replace(Regex("\\s+"), " ")
        while (true) {
            val stripped = filler.replace(t, "")
            if (stripped == t) break
            t = stripped
        }
        return t
    }

    /** One short name only: a longer sentence is a different kind of command, which the AI should handle. */
    private fun simpleName(text: String) = text.length <= 40 && text.split(" ").size <= 4 && !joiner.containsMatchIn(text)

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
