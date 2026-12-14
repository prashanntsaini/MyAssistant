package com.myassistant.data

import android.content.Context

/** The owner's own fixes for words the microphone keeps getting wrong. Kept on the phone. */
class Corrections(context: Context) {
    private val prefs = context.getSharedPreferences("speech", Context.MODE_PRIVATE)

    private fun all(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun rightWords(): List<String> = all().values.distinct()

    private fun whole(word: String) =
        Regex("(?<![\\p{L}\\p{M}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE)

    /** Fixes what was heard. A wrong word may be given as it appears on screen (Hinglish) or in Hindi. */
    fun apply(heard: String): String {
        var text = heard
        // Longest first, so a fix for two words wins over a fix for one of them.
        for ((wrong, right) in all().entries.sortedByDescending { it.key.length }) {
            val rule = whole(wrong)
            val replacement = Regex.escapeReplacement(right)
            if (rule.containsMatchIn(text)) text = rule.replace(text, replacement)
            else {
                val roman = Lang.roman(text)
                if (rule.containsMatchIn(roman)) text = rule.replace(roman, replacement)
            }
        }
        return text
    }

    /** Handles the typed or spoken teaching commands. Returns the reply, or null for any other command. */
    fun command(text: String): String? {
        val t = text.trim().trimEnd('.', '।')
        val add = Regex("^(?:sahi|correct)\\s*:\\s*(.+?)\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE).matchEntire(t)
            ?: Regex("^(?:galat|गलत)\\s+(.+?)\\s+(?:sahi|सही)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(t)
        if (add != null) {
            val wrong = add.groupValues[1].trim().lowercase()
            val right = add.groupValues[2].trim()
            prefs.edit().putString(wrong, right).apply()
            return Lang.pick("ठीक है, अब $wrong को $right लिखूँगा।", "Okay, I will write $right for $wrong.")
        }
        val remove = Regex("^(?:sahi hatao|remove correction)\\s*:?\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(t)
        if (remove != null) {
            val wrong = remove.groupValues[1].trim().lowercase()
            if (!prefs.contains(wrong)) return Lang.pick("यह सुधार सेव नहीं है।", "That correction is not saved.")
            prefs.edit().remove(wrong).apply()
            return Lang.pick("सुधार हटा दिया।", "Correction removed.")
        }
        if (t.lowercase() == "sahi list" || t.lowercase() == "correction list") {
            val list = all().entries.joinToString("; ") { "${it.key} = ${it.value}" }
            return list.ifEmpty { Lang.pick("अभी कोई सुधार सेव नहीं है।", "No corrections saved yet.") }
        }
        return null
    }
}
