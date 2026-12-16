package com.myassistant.device

import android.content.Context
import com.myassistant.actions.ActionResult
import com.myassistant.data.Lang
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Mevora 3.5: the Mind and Life tabs. Mood weather, worry box, gratitude jar, sleep debt, energy map,
 * cooling-off wishlist, keep-in-touch pulse, subscription audit, life in weeks, never-miss-twice habits,
 * weighted decisions, wins list and safe-to-spend. Offline; everything stays on the phone.
 */
class LifeStore(context: Context) {
    private val prefs = context.getSharedPreferences("life", Context.MODE_PRIVATE)
    private val daily = context.getSharedPreferences("daily", Context.MODE_PRIVATE)
    private val special = SpecialStore(context)

    private fun ok(hi: String, en: String = hi) = ActionResult(true, Lang.pick(hi, en))
    private fun bad(hi: String, en: String) = ActionResult(false, Lang.pick(hi, en))
    private fun today(): LocalDate = LocalDate.now()
    private fun money(v: Double) = String.format(Locale.US, "%.2f", v).removeSuffix(".00")
    private fun dateOf(o: JSONObject, key: String = "d"): LocalDate = LocalDate.parse(o.getString(key))
    private fun key(name: String) = name.trim().lowercase()

    fun list(kind: String): List<JSONObject> {
        val a = JSONArray(prefs.getString(kind, "[]") ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    @Synchronized
    private fun write(kind: String, items: List<JSONObject>) {
        prefs.edit().putString(kind, JSONArray(items).toString()).apply()
    }

    @Synchronized
    fun remove(kind: String, index: Int) = write(kind, list(kind).filterIndexed { i, _ -> i != index })

    private fun dayName(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    // ---------- 1. Mood weather ----------

    fun moodIcon(v: Int) = listOf("", "Stormy", "Cloudy", "Okay", "Good", "Great").getOrElse(v) { "" }

    /** score 0 only reads the insight. */
    @Synchronized
    fun mood(score: Int): ActionResult {
        if (score !in 0..5) return bad("मूड 1 से 5 के बीच बताओ।", "Give a mood from 1 to 5.")
        if (score > 0) {
            val t = today().toString()
            write("mood", list("mood").filter { it.getString("d") != t } + JSONObject().put("d", t).put("v", score))
        }
        return ok(moodInsight())
    }

    fun moodInsight(): String {
        val all = list("mood")
        if (all.isEmpty()) return Lang.pick(
            "Is hafte mood logged nahi hai. Abhi bata do: Stormy, Cloudy, Okay, Good, ya Great.",
            "Nothing logged this week. Tell me now: Stormy, Cloudy, Okay, Good, or Great."
        )
        val week = all.filter { dateOf(it).isAfter(today().minusDays(7)) }.map { it.getInt("v") }
        val avg = if (week.isEmpty()) 0.0 else week.average()
        var text = "Last 7 days: ${moodIcon(Math.round(avg).toInt().coerceIn(1, 5))}, average ${money(Math.round(avg * 10) / 10.0)} of 5."
        if (all.size >= 7) {
            val byDay = all.groupBy { dateOf(it).dayOfWeek }.mapValues { e -> e.value.map { it.getInt("v") }.average() }
            val best = byDay.maxByOrNull { it.value }
            val worst = byDay.minByOrNull { it.value }
            if (best != null && worst != null && best.key != worst.key) {
                text += " Your best day is ${dayName(best.key)}, your hardest is ${dayName(worst.key)}."
            }
        }
        return text
    }

    // ---------- 2. Worry box ----------

    @Synchronized
    fun worryAdd(text: String, days: Int): ActionResult {
        if (text.isBlank()) return bad("चिंता क्या है?", "What is the worry?")
        val d = days.coerceIn(1, 365)
        write("worry", list("worry") + JSONObject().put("text", text.trim()).put("due", today().plusDays(d.toLong()).toString()))
        return ok("चिंता बंद कर दी। $d दिन बाद पूछूँगा कि सच हुई या नहीं।", "Worry sealed. I will ask in $d days whether it came true.")
    }

    fun worryRipe(): List<Pair<Int, JSONObject>> =
        list("worry").withIndex().filter { !it.value.has("happened") && !dateOf(it.value, "due").isAfter(today()) }.map { it.index to it.value }

    @Synchronized
    fun worryResolve(index: Int, happened: Boolean) {
        write("worry", list("worry").mapIndexed { i, o -> if (i == index) o.put("happened", happened) else o })
    }

    fun worryStat(): String {
        val done = list("worry").filter { it.has("happened") }
        if (done.isEmpty()) return Lang.pick("अभी कोई चिंता जाँची नहीं गई।", "No worry checked yet.")
        val never = done.count { !it.getBoolean("happened") }
        return "$never of ${done.size} worries never happened (${never * 100 / done.size}%)."
    }

    /** Voice: add a worry, or list the ones that are ready to be checked. */
    fun worry(action: String, text: String, days: Int): ActionResult {
        if (action == "add") return worryAdd(text, if (days > 0) days else 3)
        val ripe = worryRipe()
        val head = if (ripe.isEmpty()) Lang.pick("कोई चिंता जाँचने लायक नहीं।", "No worry is ready to check.")
            else "Ready to check: " + ripe.joinToString("; ") { it.second.getString("text") } + ". Open Mind > Worry box to answer."
        return ok("$head ${worryStat()}")
    }

    // ---------- 3. Gratitude jar ----------

    @Synchronized
    fun gratitude(text: String): ActionResult {
        if (text.isBlank()) {
            val all = list("gratitude")
            if (all.isEmpty()) return bad("जार खाली है।", "The jar is empty. Add one thing you are grateful for.")
            val pick = all.random()
            return ok("${pick.getString("d")}: ${pick.getString("text")}")
        }
        write("gratitude", list("gratitude") + JSONObject().put("d", today().toString()).put("text", text.trim()))
        return ok("जार में डाल दिया। अब ${list("gratitude").size} बातें हैं।", "Added to the jar. It now holds ${list("gratitude").size} things.")
    }

    // ---------- 4. Sleep debt ----------

    @Synchronized
    fun sleep(hours: Double): ActionResult {
        if (hours < 0 || hours > 16 || hours.isNaN()) return bad("नींद के घंटे बताओ।", "Give hours slept, 0 to 16.")
        if (hours > 0) {
            val t = today().toString()
            write("sleep", list("sleep").filter { it.getString("d") != t } + JSONObject().put("d", t).put("h", hours))
        }
        return ok(sleepReport())
    }

    var sleepTarget: Double
        get() = prefs.getFloat("sleep_target", 8f).toDouble()
        set(value) = prefs.edit().putFloat("sleep_target", value.coerceIn(4.0, 12.0).toFloat()).apply()

    fun sleepReport(): String {
        val week = list("sleep").filter { dateOf(it).isAfter(today().minusDays(7)) }
        if (week.isEmpty()) return Lang.pick(
            "Neend logged nahi hai. Kal raat kitne ghante soye?",
            "No sleep logged yet. How many hours did you sleep last night?"
        )
        val debt = week.sumOf { sleepTarget - it.getDouble("h") }
        val avg = week.sumOf { it.getDouble("h") } / week.size
        return if (debt > 0.5) "Sleep debt this week: ${money(Math.round(debt * 10) / 10.0)} hours (average ${money(Math.round(avg * 10) / 10.0)} h against a ${money(sleepTarget)} h target). Sleep a little earlier tonight."
            else "No sleep debt. Average ${money(Math.round(avg * 10) / 10.0)} h a night."
    }

    // ---------- 5. Energy map ----------

    @Synchronized
    fun energy(level: Int): ActionResult {
        if (level !in 0..5) return bad("ऊर्जा 1 से 5 बताओ।", "Give energy from 1 to 5.")
        if (level > 0) write("energy", list("energy") + JSONObject().put("h", LocalTime.now().hour).put("v", level))
        return ok(energyInsight())
    }

    fun energyInsight(): String {
        val all = list("energy")
        if (all.size < 6) return Lang.pick("सही पैटर्न के लिए दिन में कुछ बार ऊर्जा दर्ज करो (${all.size}/6)।", "Log your energy a few times a day to find your peak hour (${all.size}/6).")
        val byHour = all.groupBy { it.getInt("h") }.filter { it.value.size >= 2 }.mapValues { e -> e.value.map { it.getInt("v") }.average() }
        val best = byHour.maxByOrNull { it.value } ?: return "Log at the same hours on different days to see a pattern."
        val low = byHour.minByOrNull { it.value }
        var text = "Your peak hour is ${hourLabel(best.key)}. Keep your hardest work there."
        if (low != null && low.key != best.key) text += " Lowest around ${hourLabel(low.key)}: rest or do easy tasks."
        return text
    }

    private fun hourLabel(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

    // ---------- 6. Cooling-off wishlist ----------

    @Synchronized
    fun wishAdd(item: String, price: Double, days: Int): ActionResult {
        if (item.isBlank() || !(price > 0) || price.isInfinite()) return bad("चीज़ और कीमत बताओ।", "Give the item and its price.")
        val d = if (days > 0) days.coerceAtMost(365) else 7
        write("wish", list("wish") + JSONObject().put("item", item.trim()).put("price", price).put("due", today().plusDays(d.toLong()).toString()))
        val hours = special.hourly.let { if (it > 0) " That is ${money(Math.round(price / it * 10) / 10.0)} hours of your work." else "" }
        return ok("$item को $d दिन इंतज़ार की सूची में रखा।", "$item is on the cooling-off list for $d days.$hours")
    }

    fun wishList(): String {
        val all = list("wish")
        if (all.isEmpty()) return Lang.pick("इंतज़ार की सूची खाली है।", "The cooling-off list is empty.")
        return all.joinToString("; ") { "${it.getString("item")} Rs ${money(it.getDouble("price"))} (${wishState(it)})" }
    }

    fun wishState(o: JSONObject): String {
        val left = ChronoUnit.DAYS.between(today(), dateOf(o, "due"))
        return if (left <= 0) "ready to decide" else "wait $left more days"
    }

    fun wishHours(o: JSONObject): String =
        special.hourly.let { if (it > 0) "%.1f hours of work".format(o.getDouble("price") / it) else "set your hourly pay in Special" }

    /** Decide on a ripe wish. Dropping it counts towards the money saved. */
    @Synchronized
    fun wishDecide(index: Int, buy: Boolean) {
        val all = list("wish")
        val item = all.getOrNull(index) ?: return
        if (!buy) prefs.edit().putFloat("wish_saved", prefs.getFloat("wish_saved", 0f) + item.getDouble("price").toFloat()).apply()
        write("wish", all.filterIndexed { i, _ -> i != index })
    }

    fun wishSaved() = prefs.getFloat("wish_saved", 0f).toDouble()

    // ---------- 7. Keep-in-touch pulse ----------

    @Synchronized
    fun personAdd(name: String, everyDays: Int): ActionResult {
        if (name.isBlank()) return bad("नाम बताओ।", "Whose name?")
        val n = if (everyDays > 0) everyDays.coerceAtMost(365) else 14
        write("person", list("person").filter { key(it.getString("name")) != key(name) } +
            JSONObject().put("name", name.trim()).put("every", n).put("last", today().toString()))
        return ok("$name से हर $n दिन में बात याद दिलाऊँगा।", "I will nudge you to talk to $name every $n days.")
    }

    @Synchronized
    fun personTouch(name: String): ActionResult {
        val all = list("person")
        val i = all.indexOfFirst { key(it.getString("name")).contains(key(name)) && name.isNotBlank() }
        if (i < 0) return bad("$name सूची में नहीं है।", "$name is not on the list. Add them first.")
        write("person", all.mapIndexed { j, o -> if (j == i) o.put("last", today().toString()) else o })
        return ok("${all[i].getString("name")} से बात दर्ज की।", "Logged a catch-up with ${all[i].getString("name")}.")
    }

    /** Days since the last talk minus the wanted gap: above zero means overdue. */
    fun personLate(o: JSONObject): Long = ChronoUnit.DAYS.between(dateOf(o, "last"), today()) - o.getInt("every")

    fun personLine(o: JSONObject): String {
        val late = personLate(o)
        val since = ChronoUnit.DAYS.between(dateOf(o, "last"), today())
        return if (late > 0) "${o.getString("name")}: $late days overdue (last talk $since days ago)"
            else "${o.getString("name")}: all good, next in ${-late} days"
    }

    fun peopleOverdue(): List<JSONObject> = list("person").filter { personLate(it) > 0 }.sortedByDescending { personLate(it) }

    fun person(name: String, everyDays: Int, touched: Boolean): ActionResult {
        if (name.isNotBlank() && touched) return personTouch(name)
        if (name.isNotBlank()) return personAdd(name, everyDays)
        val late = peopleOverdue()
        return ok(if (late.isEmpty()) Lang.pick("सबसे बात हो चुकी है।", "You are in touch with everyone.") else late.joinToString("; ") { personLine(it) })
    }

    // ---------- 8. Subscription audit ----------

    @Synchronized
    fun subAdd(name: String, monthly: Double): ActionResult {
        if (name.isBlank() || !(monthly > 0) || monthly.isInfinite()) return bad("नाम और महीने का खर्च बताओ।", "Give the name and monthly cost.")
        write("sub", list("sub").filter { key(it.getString("name")) != key(name) } +
            JSONObject().put("name", name.trim()).put("cost", monthly).put("used", today().toString()))
        return ok("$name जोड़ा।", "Added $name at Rs ${money(monthly)} a month.")
    }

    @Synchronized
    fun subUsed(name: String): ActionResult {
        val all = list("sub")
        val i = all.indexOfFirst { key(it.getString("name")).contains(key(name)) && name.isNotBlank() }
        if (i < 0) return bad("$name नहीं मिला।", "No subscription called $name.")
        write("sub", all.mapIndexed { j, o -> if (j == i) o.put("used", today().toString()) else o })
        return ok("${all[i].getString("name")} का इस्तेमाल दर्ज किया।", "Logged that you used ${all[i].getString("name")} today.")
    }

    fun subUnusedDays(o: JSONObject) = ChronoUnit.DAYS.between(dateOf(o, "used"), today())

    fun subTotal() = list("sub").sumOf { it.getDouble("cost") }

    fun subAudit(): String {
        val all = list("sub")
        if (all.isEmpty()) return Lang.pick("कोई subscription दर्ज नहीं।", "No subscriptions saved.")
        val stale = all.filter { subUnusedDays(it) >= 30 }
        var text = "${all.size} subscription${if (all.size == 1) "" else "s"} cost Rs ${money(subTotal())} a month, Rs ${money(subTotal() * 12)} a year."
        if (stale.isNotEmpty()) text += " Unused for 30+ days: " + stale.joinToString(", ") { it.getString("name") } +
            ". Cancelling saves Rs ${money(stale.sumOf { it.getDouble("cost") } * 12)} a year."
        return text
    }

    fun subscription(name: String, monthly: Double, used: Boolean): ActionResult {
        if (name.isNotBlank() && used) return subUsed(name)
        if (name.isNotBlank() && monthly > 0) return subAdd(name, monthly)
        return ok(subAudit())
    }

    // ---------- 9. Life in weeks ----------

    var birth: String
        get() = prefs.getString("birth", "") ?: ""
        set(value) = prefs.edit().putString("birth", value).apply()

    fun birthDate(): LocalDate? = runCatching { LocalDate.parse(birth) }.getOrNull()?.takeIf { !it.isAfter(today()) }

    /** Weeks lived out of 80 years (4160 weeks). */
    fun weeksLived(): Int = birthDate()?.let { ChronoUnit.WEEKS.between(it, today()).toInt().coerceIn(0, LIFE_WEEKS) } ?: 0

    fun weeksText(): String {
        if (birthDate() == null) return "Enter your birth date as yyyy-MM-dd."
        val lived = weeksLived()
        return "You have lived $lived of about $LIFE_WEEKS weeks (${lived * 100 / LIFE_WEEKS}%). Roughly ${LIFE_WEEKS - lived} weeks remain if you reach 80."
    }

    // ---------- 10. Never-miss-twice habits ----------

    @Synchronized
    fun habitAdd(name: String): ActionResult {
        if (name.isBlank()) return bad("आदत का नाम बताओ।", "Name the habit.")
        if (list("habit2").any { key(it.getString("name")) == key(name) }) return ok("यह पहले से है।", "That habit already exists.")
        write("habit2", list("habit2") + JSONObject().put("name", name.trim()).put("days", JSONArray()))
        return ok("$name जोड़ी। एक दिन छूटे तो चलेगा, दो नहीं।", "Added $name. One missed day is fine, never two in a row.")
    }

    @Synchronized
    fun habitDone(name: String): ActionResult {
        val all = list("habit2")
        val i = all.indexOfFirst { key(it.getString("name")) == key(name) }
        if (i < 0) return habitAdd(name).also { if (it.ok) habitDone(name) }
        val days = all[i].getJSONArray("days")
        val t = today().toString()
        val have = (0 until days.length()).any { days.getString(it) == t }
        if (!have) days.put(t)
        write("habit2", all)
        return ok("${all[i].getString("name")}: streak ${habitStreak(all[i])} दिन।", "${all[i].getString("name")}: streak ${habitStreak(all[i])} days.")
    }

    private fun habitDates(o: JSONObject): List<LocalDate> {
        val a = o.getJSONArray("days")
        return (0 until a.length()).map { LocalDate.parse(a.getString(it)) }.distinct().sortedDescending()
    }

    /** The streak survives one missed day, but not two in a row. */
    fun habitStreak(o: JSONObject): Int {
        val ds = habitDates(o)
        if (ds.isEmpty() || ChronoUnit.DAYS.between(ds[0], today()) > 2) return 0
        var n = 1
        for (i in 1 until ds.size) {
            if (ChronoUnit.DAYS.between(ds[i], ds[i - 1]) <= 2) n++ else break
        }
        return n
    }

    fun habitState(o: JSONObject): String {
        val ds = habitDates(o)
        if (ds.isEmpty()) return "not started"
        return when (ChronoUnit.DAYS.between(ds[0], today())) {
            0L -> "done today"
            1L -> "do it today"
            2L -> "DO IT TODAY or the streak breaks"
            else -> "streak broken, start again"
        }
    }

    fun habit(name: String, done: Boolean): ActionResult {
        if (name.isNotBlank()) return if (done) habitDone(name) else habitAdd(name)
        val all = list("habit2")
        return ok(if (all.isEmpty()) Lang.pick("कोई आदत नहीं।", "No habits yet.")
            else all.joinToString("; ") { "${it.getString("name")}: streak ${habitStreak(it)}, ${habitState(it)}" })
    }

    // ---------- 11. Weighted decision ----------

    /**
     * criteria: "price 5, quality 4, brand 2" (a name, then its weight).
     * options: "Phone A: 7,8,5; Phone B: 9,6,6" (scores in the same order, 0 to 10).
     */
    fun decide(criteria: String, options: String): String {
        val crit = criteria.split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { c ->
            val weight = c.substringAfterLast(' ', "").toDoubleOrNull() ?: return "Write each criterion as a name and a weight, for example: price 5, quality 4."
            c.substringBeforeLast(' ').ifBlank { "criterion" } to weight
        }
        if (crit.size < 2) return "Add at least two criteria."
        val total = crit.sumOf { it.second }
        if (!(total > 0)) return "The weights must add up to more than zero."
        val rows = options.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }.map { r ->
            val name = r.substringBefore(':').trim()
            val scores = r.substringAfter(':', "").split(",").map { it.trim().toDoubleOrNull() }
            if (scores.size != crit.size || scores.any { it == null }) return "\"$name\" needs exactly ${crit.size} scores, separated by commas."
            name to scores.indices.sumOf { scores[it]!! * crit[it].second } / total
        }
        if (rows.size < 2) return "Add at least two options."
        val sorted = rows.sortedByDescending { it.second }
        return sorted.mapIndexed { i, r -> "${i + 1}. ${r.first}: ${money(Math.round(r.second * 100) / 100.0)} / 10" }.joinToString("\n") +
            "\nThe numbers favour ${sorted[0].first}. If your gut disagrees, a weight is probably wrong."
    }

    // ---------- 12. Wins list ----------

    @Synchronized
    fun win(text: String): ActionResult {
        if (text.isBlank()) {
            val week = winsThisWeek()
            return ok(if (week.isEmpty()) Lang.pick("इस हफ़्ते अभी कोई जीत नहीं। छोटी भी चलेगी।", "No wins this week yet. Even a small one counts.")
                else "This week: ${week.size} win${if (week.size == 1) "" else "s"}. " + week.takeLast(8).joinToString("; ") { it.getString("text") })
        }
        write("win", list("win") + JSONObject().put("d", today().toString()).put("text", text.trim()))
        return ok("जीत दर्ज। इस हफ़्ते ${winsThisWeek().size}।", "Win saved. ${winsThisWeek().size} this week.")
    }

    fun winsThisWeek(): List<JSONObject> = list("win").filter { dateOf(it).isAfter(today().minusDays(7)) }

    // ---------- 13. Safe to spend today ----------

    /** Same storage as the daily helper, so the budget and expenses are shared with it. */
    fun setBudget(amount: Double) {
        if (amount > 0 && !amount.isInfinite()) daily.edit().putFloat("budget", amount.toFloat()).apply()
    }

    @Synchronized
    fun addExpense(amount: Double, what: String) {
        if (!(amount > 0) || amount.isInfinite()) return
        val a = JSONArray(daily.getString("expenses", "[]") ?: "[]")
        a.put(JSONObject().put("d", today().toString()).put("a", amount).put("w", what))
        daily.edit().putString("expenses", a.toString()).apply()
    }

    fun safeToSpend(): ActionResult {
        val budget = daily.getFloat("budget", 0f).toDouble()
        if (budget <= 0) return bad(
            "Monthly budget set nahi hai. Ek number bolo, jaise 20000.",
            "No monthly budget yet. Say a number, like: set my budget to 20000."
        )
        val a = JSONArray(daily.getString("expenses", "[]") ?: "[]")
        val rows = (0 until a.length()).map { a.getJSONObject(it) }
        val month = today().toString().take(7)
        val thisMonth = rows.filter { it.getString("d").startsWith(month) }
        val spent = thisMonth.sumOf { it.getDouble("a") }
        val spentToday = thisMonth.filter { it.getString("d") == today().toString() }.sumOf { it.getDouble("a") }
        val daysLeft = today().lengthOfMonth() - today().dayOfMonth + 1
        val allowance = (budget - (spent - spentToday)) / daysLeft
        val left = allowance - spentToday
        return ok(
            if (left >= 0) "आज Rs ${money(left)} और खर्च कर सकते हो। रोज़ का हिस्सा Rs ${money(allowance)}।" else "आज का हिस्सा Rs ${money(-left)} पार हो गया।",
            if (budget - spent < 0) "You are Rs ${money(spent - budget)} over the monthly budget."
                else if (left >= 0) "You can spend Rs ${money(left)} more today. Your daily share is Rs ${money(allowance)} ($daysLeft days left)."
                else "You are Rs ${money(-left)} over today's share of Rs ${money(allowance)}."
        )
    }

    fun spendValue(): String {
        if (daily.getFloat("budget", 0f) <= 0f) return "—"
        val rs = Regex("""Rs\s+([0-9]+(?:\.[0-9]+)?)""").find(safeToSpend().message)?.groupValues?.getOrNull(1)
        return if (rs == null) "—" else "₹$rs"
    }

    fun spendHint(): String = if (daily.getFloat("budget", 0f) <= 0f) "Set a budget" else "Left today"

    fun moodValue(): String {
        val todayMood = list("mood").find { it.optString("d") == today().toString() } ?: return "—"
        return moodIcon(todayMood.optInt("v"))
    }

    fun moodHint(): String = if (list("mood").isEmpty()) "Tap to log" else "Today"

    fun sleepValue(): String {
        val last = list("sleep").maxByOrNull { it.optString("d") } ?: return "—"
        return "${money(last.optDouble("h"))}h"
    }

    fun sleepHint(): String = if (list("sleep").isEmpty()) "Last night" else "of ${money(sleepTarget)}h"

    companion object {
        const val LIFE_WEEKS = 4160
    }
}
