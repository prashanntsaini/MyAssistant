package com.myassistant.agent

/** Understands "play this on YouTube" in any word order. Pure Kotlin, so it can be tested on a computer. */
object YtCommand {
    data class Play(val song: String, val app: String, val fullscreen: Boolean)

    private fun word(p: String) = Regex("(?<!\\S)(?:$p)(?!\\S)")

    private val glued = Regex("(kro|karo|do)(?=full ?screen)")
    private val youtube = word("(?:(?:on|in) )?(?:youtube|you tube|यूट्यूब)(?: music)?(?: (?:par|pe|pr|per|me|mein|पर|में))?")
    private val full = word("(?:(?:in|on) )?(?:full ?screen|फुल ?स्क्रीन)(?: (?:par|pe|pr|me|mein|पर|में))?(?: (?:karke|kar ke|karo|kro|kar do))?")
    private val verb = word("(?:play|chala|laga|baja|suna)(?: (?:karo|kro|kar do|kar de|krdo|do|de|dijiye))|play|chalao|chalado|bajao|lagao|sunao|चलाओ|चला दो|बजाओ|सुनाओ|प्ले करो")
    private val noun = word("song|gaana|gana|गाना|सॉन्ग")
    private val extra = word("bhai|yaar|please|plz|zara|are|arre")
    private val edge = Regex("^(?:(?:par|pe|pr|aur|and|ka|पर) )+|(?: (?:par|pe|pr|aur|and|ka|पर))+$")
    private val notPlay = word("search|dhundo|dhoondo|structure|layout|kaise|kya|how|what|mat|band|pause|stop|message|msg|whatsapp|bhejo")

    private val replay = Regex("(?:(?:are|bhai) )?(?:phir se|fir se|dobara|wahi|same) (?:(?:wala )?(?:song|gaana|gana) )?(?:play|chalao|bajao|lagao|sunao|chala do|play karo|play kro)(?: bhai)?")

    /** "dobara chalao": the person wants the last song again. */
    fun isReplay(t: String): Boolean = replay.matches(t.lowercase().trim().trimEnd('.', '!', '?'))

    fun parse(t: String): Play? {
        var s = glued.replace(t.lowercase().trim().trimEnd('.', '!', '?', '।'), "$1 ")
        if (!youtube.containsMatchIn(s) || notPlay.containsMatchIn(s)) return null
        val app = if (s.contains("youtube music")) "youtube music" else "youtube"
        val wantsFull = full.containsMatchIn(s)
        if (!wantsFull && !verb.containsMatchIn(s) && !noun.containsMatchIn(s)) return null
        for (r in listOf(youtube, full, verb, noun, extra)) s = r.replace(s, " ")
        s = edge.replace(s.replace(Regex("\\s+"), " ").trim(), "").trim()
        if (s.isEmpty() || s in setOf("koi", "ek", "ye", "yeh", "wo", "woh", "video", "par", "pe")) return null
        return Play(s, app, wantsFull)
    }
}
