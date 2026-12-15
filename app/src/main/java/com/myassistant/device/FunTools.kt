package com.myassistant.device

import android.content.Context
import com.myassistant.actions.ActionResult
import com.myassistant.data.Lang
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Party games and fun. Works offline. */
class FunTools(context: Context) {
    private val prefs = context.getSharedPreferences("fun", Context.MODE_PRIVATE)

    private fun ok(hi: String, en: String = hi) = ActionResult(true, Lang.pick(hi, en))
    private fun bad(hi: String, en: String) = ActionResult(false, Lang.pick(hi, en))
    private fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()
    private fun get(key: String) = prefs.getString(key, "") ?: ""

    /** 0 starts a new game. */
    fun guess(n: Int): ActionResult {
        val secret = get("secret").toIntOrNull()
        if (n <= 0 || secret == null) {
            put("secret", Random.nextInt(1, 101).toString())
            put("tries", "0")
            return ok("1 से 100 के बीच एक नंबर सोच लिया। बोलो: guess 50", "I picked a number from 1 to 100. Say: guess 50")
        }
        val tries = (get("tries").toIntOrNull() ?: 0) + 1
        put("tries", tries.toString())
        if (n == secret) {
            put("secret", "")
            return ok("सही जवाब! $tries बार में पकड़ लिया।", "Correct! You got it in $tries tries.")
        }
        return if (n < secret) ok("और बड़ा सोचो।", "Higher.") else ok("और छोटा सोचो।", "Lower.")
    }

    fun rockPaper(choice: String): ActionResult {
        val mine = when (choice.trim().lowercase()) {
            "stone", "rock", "patthar" -> 0
            "paper", "kagaz" -> 1
            "scissors", "kainchi" -> 2
            else -> return bad("stone, paper या scissors बोलो।", "Say stone, paper or scissors.")
        }
        val app = Random.nextInt(3)
        val name = listOf("stone", "paper", "scissors")[app]
        return when ((mine - app + 3) % 3) {
            0 -> ok("मेरा भी $name। टाई!", "I chose $name too. Tie!")
            1 -> ok("मेरा $name। तुम जीते!", "I chose $name. You win!")
            else -> ok("मेरा $name। मैं जीता!", "I chose $name. I win!")
        }
    }

    /** Empty answer asks a new question. */
    fun maths(answer: String): ActionResult {
        val expected = get("maths")
        if (answer.isNotBlank() && expected.isNotEmpty()) {
            put("maths", "")
            return if (answer.trim() == expected) ok("बिल्कुल सही!", "Correct!")
                else ok("गलत। सही जवाब $expected था।", "Wrong. The answer was $expected.")
        }
        val a = Random.nextInt(6, 30)
        val b = Random.nextInt(3, 13)
        put("maths", (a * b).toString())
        return ok("$a गुणा $b कितना? बोलो: जवाब, फिर नंबर", "What is $a times $b? Say: answer, then the number")
    }

    private val riddles = listOf(
        "I have hands but cannot clap. What am I?" to "A clock",
        "The more you take from me, the bigger I get. What am I?" to "A hole",
        "I have many teeth but I never eat. What am I?" to "A comb",
        "I fly without wings and cry without eyes. What am I?" to "A cloud",
        "I have lots of keys but I open no lock. What am I?" to "A keyboard",
        "I follow you in the sun and vanish in the dark. What am I?" to "Your shadow",
        "I die the moment I drink water. What am I?" to "Fire"
    )

    fun riddle(reveal: Boolean): ActionResult {
        if (reveal) {
            val i = get("riddle").toIntOrNull() ?: return bad("पहले पहेली पूछो।", "Ask for a riddle first.")
            return ok("Answer: ${riddles[i].second}")
        }
        val i = Random.nextInt(riddles.size)
        put("riddle", i.toString())
        return ok("Riddle: ${riddles[i].first}")
    }

    fun truthOrDare(type: String): ActionResult {
        val list = if (type.trim().lowercase() == "dare") listOf(
            "Talk in a sing-song voice for the next minute.", "Make the sound of any animal.", "Do ten squats without laughing.",
            "Make your weirdest face without smiling.", "Say something sincere and kind to someone in the room.")
        else listOf(
            "What was your funniest mistake?", "What were you afraid of as a child?", "Which song do you secretly listen to?",
            "When did you last make up an excuse?", "If you could be anything for a day, what would you be?")
        return ok(list.random())
    }

    fun tambola(reset: Boolean): ActionResult {
        if (reset) {
            put("tambola", "")
            return ok("नया tambola शुरू।", "New tambola game.")
        }
        val called = get("tambola").split(",").mapNotNull { it.toIntOrNull() }
        val left = (1..90).filter { it !in called }
        if (left.isEmpty()) return ok("सारे 90 नंबर हो गए।", "All 90 numbers are done.")
        val n = left.random()
        put("tambola", (called + n).joinToString(","))
        return ok("नंबर $n", "Number $n")
    }

    fun teams(names: String, count: Int): ActionResult {
        val people = names.split(Regex(",|\\s+aur\\s+|\\s+and\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
            .let { if (it.size > 1) it else names.trim().split(Regex("\\s+")) }
        val n = if (count < 2) 2 else count
        if (people.size < n) return bad("और नाम बताओ।", "Give me more names.")
        val mixed = people.shuffled()
        return ok((0 until n).joinToString("; ") { t ->
            "Team ${t + 1}: " + mixed.filterIndexed { i, _ -> i % n == t }.joinToString(", ")
        })
    }

    @Synchronized
    fun score(player: String, points: Int, reset: Boolean): ActionResult {
        if (reset) {
            put("scores", "")
            return ok("Score साफ़ कर दिया।", "Scores cleared.")
        }
        val all = JSONObject(get("scores").ifEmpty { "{}" })
        if (player.isNotBlank() && points != 0) {
            val name = player.trim().lowercase()
            put("scores", all.put(name, all.optInt(name) + points).toString())
        }
        val text = all.keys().asSequence().sortedByDescending { all.getInt(it) }.joinToString("; ") { "$it: ${all.getInt(it)}" }
        return if (text.isEmpty()) ok("अभी कोई score नहीं।", "No scores yet.") else ok(text)
    }

    fun motivation() = ok(listOf(
        "A small step today becomes a big win tomorrow.", "Go slowly, but do not stop.", "Start with just the first five minutes of the hard thing.",
        "Being better than yesterday is enough.", "A mistake means you are trying.").random())

    fun twister() = ok(listOf(
        "She sells seashells by the seashore.", "Peter Piper picked a peck of pickled peppers.",
        "How much wood would a woodchuck chuck if a woodchuck could chuck wood?", "Red lorry, yellow lorry, red lorry, yellow lorry.").random())
}
