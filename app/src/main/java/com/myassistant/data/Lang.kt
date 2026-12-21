package com.myassistant.data

/** Which language the current command is in, and Devanagari to Hinglish for the screen. */
object Lang {
    /** English only now. Set to true to bring back Hindi replies (Devanagari, shown as Hinglish through roman()). */
    const val hindi = false

    fun pick(hi: String, en: String) = if (hindi) hi else en

    private val consonants = "क:k ख:kh ग:g घ:gh ङ:n च:ch छ:chh ज:j झ:jh ञ:n ट:t ठ:th ड:d ढ:dh ण:n त:t थ:th द:d ध:dh न:n प:p फ:ph ब:b भ:bh म:m य:y र:r ल:l व:v श:sh ष:sh स:s ह:h ळ:l"
        .split(" ").associate { it[0] to it.substring(2) }
    private val vowels = "अ:a आ:aa इ:i ई:ee उ:u ऊ:oo ऋ:ri ए:e ऐ:ai ओ:o औ:au ऑ:o"
        .split(" ").associate { it[0] to it.substring(2) }
    private val matras = "ा:aa ि:i ी:ee ु:u ू:oo ृ:ri े:e ै:ai ो:o ौ:au ॉ:o ॅ:e"
        .split(" ").associate { it[0] to it.substring(2) }
    private val word = Regex("[\u0900-\u0963\u0971-\u097F]+")

    /** Words people write their own way, which letter by letter rules get wrong. */
    private val common = "में:mein मैं:main हूँ:hoon है:hai हैं:hain नहीं:nahi नही:nahi हाँ:haan यह:yeh ये:ye वह:woh वो:woh क्यों:kyun क्यूँ:kyun कुछ:kuch और:aur बहुत:bahut लिए:liye लिये:liye चाहिए:chahiye चाहिये:chahiye हुआ:hua हुई:hui हुए:hue गया:gaya गई:gayi गयी:gayi गए:gaye आवाज़:awaaz आवाज:awaaz अच्छा:accha अच्छी:acchi अच्छे:acche ज़्यादा:zyada ज्यादा:zyada वाला:wala वाली:wali वाले:wale वापस:wapas पहले:pehle रहना:rehna कहना:kehna कह:keh रह:reh पहला:pehla यहाँ:yahan वहाँ:wahan कहाँ:kahan यहां:yahan वहां:wahan कहां:kahan क्योंकि:kyunki आज:aaj आप:aap आपका:aapka आपकी:aapki आपके:aapke आपको:aapko आया:aaya आयी:aayi आई:aayi आए:aaye आओ:aao जाओ:jao जाना:jana जा:ja रहा:raha रही:rahi रहे:rahe बात:baat काम:kaam नाम:naam याद:yaad साथ:saath बाद:baad रात:raat सात:saat आठ:aath पाँच:paanch दिखाओ:dikhao बताओ:batao सुनाओ:sunao लगाओ:lagao बनाओ:banao चलाओ:chalao जाएंगे:jayenge जाएगा:jayega आएगा:aayega रुपये:rupaye रुपए:rupaye फ़ोन:phone वक़्त:waqt ज्ञान:gyaan विज्ञान:vigyan दोनों:dono लोगों:logon भाई:bhai कोई:koi हुं:hoon करूँ:karun करूं:karun जाऊँ:jaun जाऊं:jaun आऊँगा:aaunga पीजिए:pijiye दवाई:dawai दवा:dawa मोबाइल:mobile"
        .split(" ").associate { nfd(it.substringBefore(':')) to it.substringAfter(':') }

    private fun nfd(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)

    private class Part(var head: String, var vowel: String, var inherent: Boolean, var tail: String = "")

    private val romanCache = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 300
    }

    /** Devanagari to Hinglish. Remembers recent answers: the screen asks for the same text again on every redraw. */
    fun roman(text: String): String {
        if (text.none { it in '\u0900'..'\u097F' }) return text
        synchronized(romanCache) { romanCache[text]?.let { return it } }
        val out = convertText(text)
        synchronized(romanCache) { romanCache[text] = out }
        return out
    }

    private fun convertText(text: String): String = word.replace(nfd(text)) { Spelling.of(it.value) ?: common[it.value] ?: convert(it.value) }.replace('।', '.')
        .map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")

    private fun convert(w: String): String {
        val parts = mutableListOf<Part>()
        for (c in w) {
            val last = parts.lastOrNull()
            val consonant = consonants[c]
            when {
                consonant != null -> {
                    if (last?.tail == "n" && c in "पफबभम") last.tail = "m"
                    parts.add(Part(consonant, "a", true))
                }
                c in vowels -> {
                    val sound = if (c == 'ए' && (last?.vowel == "i" || last?.vowel == "ee")) "ye" else vowels.getValue(c)
                    parts.add(Part("", sound, false))
                }
                c in matras -> last?.let { it.vowel = matras.getValue(c); it.inherent = false }
                c == '्' -> last?.let { it.vowel = ""; it.inherent = false }
                c == '़' -> last?.let { if (it.head == "ph") it.head = "f" else if (it.head == "j") it.head = "z" }
                c == 'ं' || c == 'ँ' -> last?.let { it.tail = "n" }
                c == 'ः' -> last?.let { it.tail = "h" }
            }
        }
        // Hindi drops many unwritten "a" sounds: at the end of a word, and between two voiced syllables.
        for (i in parts.indices.reversed()) {
            val p = parts[i]
            if (!p.inherent || p.tail.isNotEmpty() || i == 0) continue
            // A last "a" stays after a joined letter only where it is spoken (mitra, satya).
            val atEnd = i == parts.lastIndex && (parts[i - 1].vowel.isNotEmpty() || p.head !in setOf("r", "y", "v"))
            val middle = i < parts.lastIndex && parts[i - 1].vowel.isNotEmpty() &&
                parts[i + 1].head.isNotEmpty() && parts[i + 1].vowel.isNotEmpty()
            if (atEnd || middle) p.vowel = ""
        }
        // Casual spelling: a long vowel at the end is written short (kya, theek, pani).
        parts.lastOrNull()?.let {
            if (it.tail.isEmpty()) it.vowel = when (it.vowel) { "aa" -> "a"; "ee" -> "i"; "oo" -> "u"; else -> it.vowel }
            else if (it.tail == "n" && it.vowel == "e") it.vowel = "ei"
        }
        return parts.joinToString("") { it.head + it.vowel + it.tail }
    }
}
