package com.myassistant.data

import android.content.Context

/**
 * The built-in dictionary (about 5,100 English and Hinglish words) and a gentle spell fixer.
 *
 * - words.txt: common English words and Hinglish (Hindi written in English letters), most common first.
 * - variants.txt: "wrong=right" pairs for the way people really mistype or the microphone mishears
 *   (nhi = nahi, krdo = kar do, whatsup = whatsapp, mevora spelled five ways, ...).
 *
 * The fixer is careful on purpose: it only touches a word that is NOT in the dictionary, is one letter away
 * from the word it should be (same first letter, and no one-letter swaps in short words), is not a name (after "call", "open", "play"... or before "ko", "se"...),
 * and is not written in capitals. A word it is unsure about is left exactly as it was.
 */
object Dictionary {
    private class Data(
        val rank: HashMap<String, Int>,
        val index: HashMap<String, MutableList<String>>,
        val variants: HashMap<String, String>
    )

    @Volatile private var data: Data? = null

    /** How many words are loaded (0 until load() has run). */
    val size: Int get() = data?.rank?.size ?: 0

    /** How many "wrong = right" pairs are loaded. */
    val variantCount: Int get() = data?.variants?.size ?: 0

    val ready: Boolean get() = data != null

    /** Reads the two files from the app. Takes a fraction of a second; call it off the main thread. */
    @Synchronized
    fun load(context: Context) {
        if (data != null) return
        runCatching {
            val rank = HashMap<String, Int>()
            context.assets.open("words.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val word = line.trim().lowercase()
                    if (word.isNotEmpty() && word !in rank) rank[word] = rank.size
                }
            }
            val index = HashMap<String, MutableList<String>>()
            for (word in rank.keys) {
                if (word.length < 3 || word.length > 16) continue
                for (del in deletes(word)) index.getOrPut(del) { mutableListOf() }.add(word)
            }
            val variants = HashMap<String, String>()
            context.assets.open("variants.txt").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val at = line.indexOf('=')
                    if (at > 0) variants[line.substring(0, at).trim().lowercase()] = line.substring(at + 1).trim()
                }
            }
            data = Data(rank, index, variants)
        }
    }

    fun contains(word: String): Boolean = data?.rank?.containsKey(word.lowercase()) == true

    // Words after which a name is expected, and small words that follow a name in Hinglish.
    private val beforeName = setOf(
        "call", "dial", "phone", "message", "text", "sms", "whatsapp", "open", "play", "search", "find", "to", "for",
        "from", "with", "named", "name", "tell", "ask", "email", "mail", "launch", "show", "start"
    )
    private val afterName = setOf("ko", "se", "ka", "ki", "ke", "ne", "ko,")
    private val token = Regex("[A-Za-z]+")

    /** Only the known "wrong = right" pairs. Safe to use on anything. */
    fun canon(text: String): String = rewrite(text, spell = false, keep = emptySet())

    /**
     * Known pairs, then one-letter spelling fixes for words that are not in the dictionary.
     * Words in [keep] (lower case) are never touched: names and words the owner taught.
     */
    fun fix(text: String, keep: Set<String> = emptySet()): String = rewrite(text, spell = true, keep = keep)

    private fun rewrite(text: String, spell: Boolean, keep: Set<String>): String {
        val d = data ?: return text
        val tokens = token.findAll(text).toList()
        if (tokens.isEmpty()) return text
        val out = StringBuilder(text.length + 8)
        var last = 0
        for ((n, m) in tokens.withIndex()) {
            val raw = m.value
            val low = raw.lowercase()
            var replacement: String? = if (low in keep) null else d.variants[low]
            if (replacement == null && spell && low.length >= 4 && low !in keep && !d.rank.containsKey(low)) {
                val shouting = raw.length > 1 && raw.all { it.isUpperCase() }
                val name = raw[0].isUpperCase() && n > 0
                val prev = tokens.getOrNull(n - 1)?.value?.lowercase()
                val next = tokens.getOrNull(n + 1)?.value?.lowercase()
                val afterVerb = prev != null && prev in beforeName
                val beforeKo = next != null && next in afterName
                if (!shouting && !name && !afterVerb && !beforeKo) replacement = nearest(d, low)
            }
            out.append(text, last, m.range.first)
            if (replacement != null) {
                out.append(if (raw[0].isUpperCase()) replacement.replaceFirstChar { it.uppercaseChar() } else replacement)
            } else {
                out.append(raw)
            }
            last = m.range.last + 1
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /** The most common dictionary word that is exactly one edit away, or null when there is none. */
    private fun nearest(d: Data, word: String): String? {
        val found = HashSet<String>()
        d.index[word]?.let { found.addAll(it) }
        for (del in deletes(word)) {
            if (d.rank.containsKey(del)) found.add(del)
            d.index[del]?.let { found.addAll(it) }
        }
        return found
            .filter { it.length >= 3 && it[0] == word[0] && within1(word, it) && (word.length >= 7 || !swapsOneLetter(word, it)) }
            .minByOrNull { d.rank.getValue(it) }
    }

    private fun deletes(word: String): List<String> =
        word.indices.map { word.removeRange(it, it + 1) }

    /** Same length and exactly one letter different. Too risky to fix in a short word (ravi would become rahi). */
    private fun swapsOneLetter(a: String, b: String): Boolean =
        a.length == b.length && a.indices.count { a[it] != b[it] } == 1

    /** True when the two words differ by one letter added, removed, changed, or two letters swapped. */
    private fun within1(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        while (i < la && i < lb && a[i] == b[i]) i++
        if (la == lb) {
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            return i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        }
        return if (la > lb) a.substring(i + 1) == b.substring(i) else b.substring(i + 1) == a.substring(i)
    }
}
