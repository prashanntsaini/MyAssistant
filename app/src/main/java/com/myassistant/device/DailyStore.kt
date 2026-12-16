package com.myassistant.device

import android.content.Context
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import com.myassistant.actions.ActionResult
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** To-do and shopping lists, daily expenses and phone status. Everything stays on the phone. */
class DailyStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("daily", Context.MODE_PRIVATE)

    private fun load(key: String) = JSONArray(prefs.getString(key, "[]"))
    private fun save(key: String, a: JSONArray) = prefs.edit().putString(key, a.toString()).apply()
    private fun key(list: String) = "list_" + list.trim().lowercase()
    private fun items(list: String) = load(key(list)).let { a -> (0 until a.length()).map { a.getString(it) }.toMutableList() }
    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    @Synchronized
    fun addItem(list: String, item: String): ActionResult {
        save(key(list), JSONArray(items(list) + item))
        return ActionResult(true, "Added $item to the $list list.")
    }

    fun showList(list: String): ActionResult {
        val all = items(list)
        return ActionResult(true, if (all.isEmpty()) "The $list list is empty." else "$list list: " + all.joinToString("; "))
    }

    @Synchronized
    fun removeItem(list: String, item: String): ActionResult {
        val all = items(list)
        val i = all.indexOfFirst { it.equals(item, ignoreCase = true) }
        if (i < 0) return ActionResult(false, "Not found. " + showList(list).message)
        val gone = all.removeAt(i)
        save(key(list), JSONArray(all))
        return ActionResult(true, "Removed $gone from the $list list.")
    }

    @Synchronized
    fun addExpense(amount: Double, what: String): ActionResult {
        if (!(amount > 0) || amount.isInfinite()) return ActionResult(false, "The amount must be a positive number.")
        save("expenses", load("expenses").put(JSONObject().put("d", today()).put("a", amount).put("w", what)))
        return ActionResult(true, "Saved Rs $amount for $what.")
    }

    /** period: today, month or all. */
    fun expenses(period: String): ActionResult {
        val prefix = when (period) { "today" -> today(); "all" -> ""; else -> today().take(7) }
        val a = load("expenses")
        val rows = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.getString("d").startsWith(prefix) }
        if (rows.isEmpty()) return ActionResult(true, "No expenses saved for this period.")
        val total = rows.sumOf { it.getDouble("a") }
        val latest = rows.takeLast(15).joinToString("; ") { "${it.getString("d")} Rs ${it.getDouble("a")} ${it.getString("w")}" }
        return ActionResult(true, "Total Rs $total in ${rows.size} entries. Latest: $latest")
    }

    fun phoneStatus(): ActionResult {
        val battery = context.getSystemService(BatteryManager::class.java)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (battery.isCharging) "charging" else "not charging"
        val free = StatFs(Environment.getDataDirectory().path).availableBytes / 1_000_000_000.0
        return ActionResult(true, "Battery $level%, $charging. Free storage %.1f GB.".format(free))
    }

    private fun ok(text: String) = ActionResult(true, text)

    @Synchronized
    fun water(add: Int): ActionResult {
        val k = "water_" + today()
        val n = prefs.getInt(k, 0) + add.coerceIn(0, 20)
        prefs.edit().putInt(k, n).apply()
        return ok("$n glasses of water today.")
    }

    /** Marks a habit done today and counts the days in a row. */
    @Synchronized
    fun habit(name: String): ActionResult {
        val k = "habit_" + name.trim().lowercase()
        val days = load(k).let { a -> (0 until a.length()).map { a.getString(it) }.toMutableSet() }
        days.add(today())
        save(k, JSONArray(days))
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val day = java.util.Calendar.getInstance()
        var streak = 0
        while (format.format(day.time) in days) { streak++; day.add(java.util.Calendar.DATE, -1) }
        return ok("$name done today. Streak: $streak days.")
    }

    @Synchronized
    fun diaryAdd(text: String): ActionResult {
        save("diary", load("diary").put(today() + ": " + text))
        return ok("Added to your diary.")
    }

    fun diaryRead(): ActionResult {
        val a = load("diary")
        if (a.length() == 0) return ok("The diary is empty.")
        return ok((maxOf(0, a.length() - 10) until a.length()).joinToString(" | ") { a.getString(it) })
    }

    fun budget(amount: Double): ActionResult {
        if (amount > 0) prefs.edit().putFloat("budget", amount.toFloat()).apply()
        val limit = prefs.getFloat("budget", 0f)
        if (limit <= 0f) return ok("No monthly budget is set.")
        val a = load("expenses")
        val month = today().take(7)
        val spent = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.getString("d").startsWith(month) }.sumOf { it.getDouble("a") }
        return ok("Monthly budget Rs $limit, spent Rs $spent, left Rs ${limit - spent}.")
    }

    fun splitBill(total: Double, people: Int): ActionResult =
        if (!(total > 0) || people < 1) ActionResult(false, "Need a total and the number of people.")
        else ok("Each of $people pays Rs %.2f.".format(total / people))

    fun emi(loan: Double, yearlyRate: Double, months: Int): ActionResult {
        if (!(loan > 0) || !(yearlyRate >= 0) || months < 1) return ActionResult(false, "Need loan, yearly rate and months.")
        val r = yearlyRate / 1200
        val pay = if (r == 0.0) loan / months else loan * r / (1 - Math.pow(1 + r, -months.toDouble()))
        return ok("EMI Rs %.0f for $months months. Total interest Rs %.0f.".format(pay, pay * months - loan))
    }

    fun daysUntil(date: String): ActionResult = runCatching {
        val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(date))
        ok(if (days >= 0) "$days days left until $date." else "$date was ${-days} days ago.")
    }.getOrElse { ActionResult(false, "Give the date as yyyy-MM-dd.") }

    fun pick(options: String): ActionResult {
        val all = options.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return if (all.isEmpty()) ActionResult(false, "No options given.") else ok("I pick ${all.random()}.")
    }

    /** Plays the ringtone on the alarm channel for 15 seconds, so a phone on silent can still be found. */
    fun ringPhone(): ActionResult {
        val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
        val tone = android.media.RingtoneManager.getRingtone(context, uri)
            ?: return ActionResult(false, "No alarm tone found.")
        tone.audioAttributes = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
        tone.play()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.stop() }, 15_000)
        return ok("Ringing for 15 seconds.")
    }

    fun copy(text: String): ActionResult {
        context.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Mevora", text))
        return ok("Copied.")
    }

    /** Opens the share sheet; the owner chooses where it goes. */
    fun share(text: String): ActionResult {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT, text)
        context.startActivity(android.content.Intent.createChooser(send, "Share")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        return ok("Share screen opened. It is not sent until you choose.")
    }

    /** Positive: the person owes the owner. Negative: the owner owes them. */
    @Synchronized
    fun udhaar(person: String, amount: Double): ActionResult {
        if (!amount.isFinite()) return ActionResult(false, "Need an amount.")
        val book = JSONObject(prefs.getString("udhaar", "{}")!!)
        val name = person.trim().lowercase()
        val total = book.optDouble(name, 0.0) + amount
        if (total == 0.0) book.remove(name) else book.put(name, total)
        prefs.edit().putString("udhaar", book.toString()).apply()
        return ok(balance(name, total))
    }

    fun udhaarList(): ActionResult {
        val book = JSONObject(prefs.getString("udhaar", "{}")!!)
        val all = book.keys().asSequence().map { balance(it, book.getDouble(it)) }.toList()
        return ok(if (all.isEmpty()) "No pending udhaar." else all.joinToString(" "))
    }

    private fun balance(name: String, total: Double) = when {
        total > 0 -> "$name owes you Rs $total."
        total < 0 -> "You owe $name Rs ${-total}."
        else -> "Settled with $name."
    }

    @Synchronized
    fun saveDate(name: String, date: String): ActionResult = runCatching {
        java.time.LocalDate.parse(date)
        val all = JSONObject(prefs.getString("dates", "{}")!!).put(name, date)
        prefs.edit().putString("dates", all.toString()).apply()
        ok("Saved $name.")
    }.getOrElse { ActionResult(false, "Give the date as yyyy-MM-dd.") }

    /** Saved birthdays and anniversaries, nearest first. */
    fun upcomingDates(): ActionResult {
        val all = JSONObject(prefs.getString("dates", "{}")!!)
        val now = java.time.LocalDate.now()
        val list = all.keys().asSequence().map { name ->
            val date = java.time.LocalDate.parse(all.getString(name))
            var next = date.withYear(now.year)
            if (next.isBefore(now)) next = date.withYear(now.year + 1)
            name to java.time.temporal.ChronoUnit.DAYS.between(now, next)
        }.sortedBy { it.second }.take(10).toList()
        return ok(if (list.isEmpty()) "No dates saved. Tell me a name and a date, like: Mom's birthday is 12 May."
            else list.joinToString("; ") { "${it.first}: in ${it.second} days" })
    }

    @Synchronized
    fun undoExpense(): ActionResult {
        val a = load("expenses")
        if (a.length() == 0) return ok("No expense to remove.")
        val last = a.remove(a.length() - 1) as JSONObject
        save("expenses", a)
        return ok("Removed Rs ${last.getDouble("a")} for ${last.getString("w")}.")
    }

    @Synchronized
    fun clearList(list: String): ActionResult {
        prefs.edit().remove(key(list)).apply()
        return ok("The $list list is now empty.")
    }

    @Synchronized
    fun stopwatch(action: String): ActionResult {
        val start = prefs.getLong("stopwatch", 0L)
        if (action == "start") {
            prefs.edit().putLong("stopwatch", System.currentTimeMillis()).apply()
            return ok("Stopwatch started.")
        }
        if (start == 0L) return ok("The stopwatch is not running.")
        val seconds = (System.currentTimeMillis() - start) / 1000
        if (action == "stop") prefs.edit().remove("stopwatch").apply()
        return ok("${seconds / 60} minutes ${seconds % 60} seconds.")
    }

    /** This month's spending grouped by item, plus last month's total for comparison. */
    fun report(): ActionResult {
        val a = load("expenses")
        val rows = (0 until a.length()).map { a.getJSONObject(it) }
        val month = java.time.YearMonth.now()
        val now = rows.filter { it.getString("d").startsWith(month.toString()) }
        val before = rows.filter { it.getString("d").startsWith(month.minusMonths(1).toString()) }.sumOf { it.getDouble("a") }
        val groups = now.groupBy { it.getString("w").trim().lowercase() }
            .map { group -> group.key to group.value.sumOf { it.getDouble("a") } }
            .sortedByDescending { it.second }
            .joinToString("; ") { "${it.first}: Rs ${it.second}" }
        return ok("This month Rs ${now.sumOf { it.getDouble("a") }}, last month Rs $before. $groups")
    }

    /** Puts lists, expenses, udhaar, dates and diary into the share sheet, so the owner can keep a copy. */
    fun backup(): ActionResult {
        val text = prefs.all.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}: ${it.value}" }
        return if (text.isEmpty()) ok("Nothing saved yet.") else share(text)
    }
}
