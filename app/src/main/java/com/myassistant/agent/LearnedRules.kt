package com.myassistant.agent

import android.content.Context
import com.myassistant.data.Lang
import com.myassistant.device.MusicBrain
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** One tool the AI ran for a command, recorded so the phone can learn from it. */
class ToolCall(val name: String, val input: JSONObject, val ok: Boolean)

/**
 * Mevora's own fast learner. It lives on the phone, needs no internet and learns from ONE example.
 *
 * When the online AI turns a sentence into exactly one safe action ("pagal wala gaana laga de" -> play_song "pagal"),
 * the sentence is turned into a pattern with a slot ("{} wala gaana laga de"). Next time any song name fits the slot,
 * and the action runs at once with no AI call: instant, free and offline.
 *
 * Safety: only harmless tools are learned (songs, YouTube, opening apps, media keys, scrolling, toggles).
 * Calls, messages, payments and anything with a confirmation are never learned.
 * If a learned rule fails twice it is removed. "Galat" right after a learned action removes that rule.
 */
class LearnedRules(context: Context) {
    private val prefs = context.getSharedPreferences("learned_rules", Context.MODE_PRIVATE)

    private class Rule(
        val id: String, val pattern: String, val tool: String,
        val slotKey: String, val fixed: JSONObject, var uses: Int, var fails: Int
    )

    private val safe = setOf(
        "play_song", "youtube_search", "app_action", "open_app", "media_control",
        "scroll_screen", "play_screen_video", "toggle_setting", "back", "home"
    )
    private val filler = Regex("^(?:please|plz|zara|bhai|yaar|ek baar)\\s+")
    private val negative = Regex("^(?:galat|wrong|ye nahi|yeh nahi|ye galat hai|yeh galat hai|galat gaana|galat song|undo)(?: (?:hai|tha|kiya|gaana|song|bhai))*$")
    private val askLearned = Regex("^(?:tune kya seekha|tumne kya seekha|what have you learned|seekha hua dikhao|kya seekha)$")
    private val clearLearned = Regex("^(?:seekha hua mita do|sab bhool jao|forget what you learned|forget everything you learned)$")

    @Volatile private var lastId: String? = null
    @Volatile private var lastAt = 0L

    private fun norm(raw: String): String {
        var t = raw.lowercase(Locale.ROOT).trim().trimEnd('.', '!', '?', '।', ',').replace(Regex("\\s+"), " ")
        while (true) {
            val s = filler.replace(t, "")
            if (s == t) break
            t = s
        }
        return t
    }

    private fun load(): MutableList<Rule> {
        val out = mutableListOf<Rule>()
        val raw = prefs.getString("rules", null) ?: return out
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Rule(o.getString("id"), o.getString("pattern"), o.getString("tool"), o.optString("slot"),
                    o.optJSONObject("fixed") ?: JSONObject(), o.optInt("uses", 1), o.optInt("fails", 0)))
            }
        }
        return out
    }

    private fun save(rules: List<Rule>) {
        val arr = JSONArray()
        rules.sortedByDescending { it.uses }.take(200).forEach {
            arr.put(JSONObject().put("id", it.id).put("pattern", it.pattern).put("tool", it.tool)
                .put("slot", it.slotKey).put("fixed", it.fixed).put("uses", it.uses).put("fails", it.fails))
        }
        prefs.edit().putString("rules", arr.toString()).apply()
    }

    private fun wholeIndex(text: String, part: String): Int {
        if (part.isEmpty()) return -1
        var from = 0
        while (true) {
            val i = text.indexOf(part, from)
            if (i < 0) return -1
            val before = i == 0 || !text[i - 1].isLetterOrDigit()
            val after = i + part.length >= text.length || !text[i + part.length].isLetterOrDigit()
            if (before && after) return i
            from = i + 1
        }
    }

    /** Called after the AI handled a sentence. Learns it when it was exactly one safe, successful action. */
    fun learnFrom(utterance: String, calls: List<ToolCall>) {
        val t = norm(utterance)
        if (t.length < 4 || t.split(" ").size > 8) return
        val call = calls.singleOrNull() ?: return
        if (!call.ok || call.name !in safe) return
        val slotCandidates = call.input.keys().asSequence()
            .filter { call.input.opt(it) is String }
            .map { it to norm(call.input.getString(it)) }
            .filter { it.second.length >= 2 && wholeIndex(t, it.second) >= 0 }
            .toList()
        val fixed = JSONObject(call.input.toString())
        val pattern: String
        var slotKey = ""
        if (slotCandidates.isEmpty()) {
            pattern = "^" + Regex.escape(t) + "$"
        } else {
            // The longest value is the part that changes (the song); short ones such as "spotify" stay as fixed words.
            val (key, value) = slotCandidates.maxByOrNull { it.second.length }!!
            val i = wholeIndex(t, value)
            val prefix = t.substring(0, i).trim()
            val suffix = t.substring(i + value.length).trim()
            // A pattern with no surrounding words would match every sentence.
            if ((prefix + suffix).length < 3) return
            pattern = "^" + (if (prefix.isEmpty()) "" else Regex.escape(prefix) + " ") + "(.+?)" +
                (if (suffix.isEmpty()) "" else " " + Regex.escape(suffix)) + "$"
            fixed.remove(key)
            slotKey = key
        }
        val rules = load()
        val same = rules.firstOrNull { it.pattern == pattern && it.tool == call.name }
        if (same != null) {
            same.uses += 1
            lastId = same.id
        } else {
            val rule = Rule(UUID.randomUUID().toString(), pattern, call.name, slotKey, fixed, 1, 0)
            rules.add(rule)
            lastId = rule.id
        }
        lastAt = System.currentTimeMillis()
        save(rules)
    }

    /** Runs a learned rule if the sentence fits one. Null when none fits (or it failed), so the AI takes over. */
    suspend fun tryHandle(raw: String, tools: Tools, onAction: (String) -> Unit): String? {
        val t = norm(raw)
        if (t.isEmpty()) return null
        val rules = load()
        for (rule in rules.sortedByDescending { it.uses }) {
            val m = runCatching { Regex(rule.pattern).matchEntire(t) }.getOrNull() ?: continue
            val input = JSONObject(rule.fixed.toString())
            if (rule.slotKey.isNotEmpty()) input.put(rule.slotKey, m.groupValues[1].trim())
            val result = tools.execute(rule.tool, input)
            onAction("${rule.tool}: ${if (result.ok) "done" else "failed"}")
            if (result.ok) {
                rule.uses += 1
                lastId = rule.id
                lastAt = System.currentTimeMillis()
                save(rules)
                return if (rule.tool == "play_song") result.message else Lang.pick("हो गया।", "Done.")
            }
            rule.fails += 1
            if (rule.fails >= 2) rules.remove(rule)
            save(rules)
            return null
        }
        return null
    }

    /** "Galat", "kya seekha", "sab bhool jao". Returns the reply, or null for any other sentence. */
    fun feedback(raw: String, music: MusicBrain): String? {
        val t = norm(raw)
        val now = System.currentTimeMillis()
        if (askLearned.matches(t)) {
            return "I learned ${load().size} phrases. " + music.summary()
        }
        if (clearLearned.matches(t)) {
            prefs.edit().clear().apply()
            music.clear()
            lastId = null
            return Lang.pick("सब भूल गया।", "Okay, I forgot everything I learned.")
        }
        if (negative.matches(t)) {
            val recentRule = lastId != null && now - lastAt < 120_000
            val recentSong = music.last()?.let { now - it.last < 120_000 } == true
            if (!recentRule && !recentSong) return null
            if (recentRule) save(load().filterNot { it.id == lastId })
            if (recentSong) music.undoLast()
            lastId = null
            return Lang.pick("ठीक है, भूल गया।", "Okay, I forgot that. Tell me the right way and I will learn it.")
        }
        return null
    }
}
