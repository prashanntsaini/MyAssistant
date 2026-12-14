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
        return ok("$a गुणा $b कितना? बोलो: जवाब, फिर नंबर", "What is $a times $b? Say: jawab, then the number")
    }

    private val riddles = listOf(
        "सुई तीन, पैर एक भी नहीं, फिर भी चलती रहती हूँ।" to "घड़ी",
        "जितना मुझमें से निकालो, उतना बड़ा हो जाता हूँ।" to "गड्ढा",
        "दाँत बहुत हैं पर खाना नहीं खाती, बाल सँवारती हूँ।" to "कंघी",
        "बिना पंख उड़ता हूँ, बिना आँख रोता हूँ।" to "बादल",
        "मेरे पास चाबियाँ बहुत हैं, पर कोई ताला नहीं खोलतीं।" to "keyboard",
        "धूप में साथ चलती हूँ, अँधेरे में गायब हो जाती हूँ।" to "परछाईं",
        "पानी पीते ही मर जाती हूँ।" to "आग"
    )

    fun riddle(reveal: Boolean): ActionResult {
        if (reveal) {
            val i = get("riddle").toIntOrNull() ?: return bad("पहले पहेली पूछो।", "Ask for a riddle first.")
            return ok("जवाब: ${riddles[i].second}")
        }
        val i = Random.nextInt(riddles.size)
        put("riddle", i.toString())
        return ok("पहेली: ${riddles[i].first}")
    }

    fun truthOrDare(type: String): ActionResult {
        val list = if (type.trim().lowercase() == "dare") listOf(
            "अगले एक मिनट तक गाकर बात करो।", "किसी जानवर की आवाज़ निकालो।", "दस बार उठक-बैठक के बिना हँसी रोक कर दिखाओ।",
            "बिना हँसे अपनी सबसे अजीब शक्ल बनाओ।", "कमरे में किसी की सच्ची तारीफ़ करो।")
        else listOf(
            "तुम्हारी सबसे मज़ेदार गलती क्या थी?", "बचपन में किस चीज़ से डर लगता था?", "कौन सा गाना छुप कर सुनते हो?",
            "आख़िरी बार झूठा बहाना कब बनाया?", "अगर एक दिन के लिए कुछ भी बन सको, तो क्या बनोगे?")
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
        "आज का छोटा कदम कल की बड़ी जीत बनेगा।", "धीरे चलो, पर रुको मत।", "जो मुश्किल लग रहा है, उसका पहला पाँच मिनट शुरू करो।",
        "कल से बेहतर होना ही काफ़ी है।", "गलती का मतलब है कि तुम कोशिश कर रहे हो।").random())

    fun twister() = ok(listOf(
        "कच्चा पापड़, पक्का पापड़।", "चंदू के चाचा ने चंदू की चाची को चाँदनी चौक में चटनी चटाई।",
        "पीतल के पतीले में पपीता पीला पीला।", "खड़क सिंह के खड़कने से खड़कती हैं खिड़कियाँ।").random())
}
