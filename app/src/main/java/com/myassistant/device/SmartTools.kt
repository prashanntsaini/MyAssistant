package com.myassistant.device

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import com.myassistant.actions.ActionResult
import com.myassistant.data.Lang
import org.json.JSONObject
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/** Offline helpers: maths, money, study and daily life. Data stays on the phone. */
class SmartTools(private val context: Context) {
    private val prefs = context.getSharedPreferences("smart", Context.MODE_PRIVATE)

    private fun ok(hi: String, en: String) = ActionResult(true, Lang.pick(hi, en))
    private fun bad(hi: String, en: String) = ActionResult(false, Lang.pick(hi, en))
    private fun positive(v: Double) = v > 0 && !v.isInfinite()
    private fun num(v: Double) =
        if (v == floor(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString()
        else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    private fun load(key: String) = JSONObject(prefs.getString(key, "{}") ?: "{}")
    private fun save(key: String, o: JSONObject) = prefs.edit().putString(key, o.toString()).apply()
    private fun id(name: String) = name.trim().lowercase()

    /** Everything saved by these helpers, for search and backup. */
    fun saved(): Map<String, Any?> = prefs.all

    // 1. Calculator
    fun calculate(expression: String): ActionResult {
        val s = expression.lowercase()
            .replace("multiplied by", "*").replace("divided by", "/").replace("into", "*")
            .replace("plus", "+").replace("minus", "-").replace("times", "*")
            .replace("of", "*").replace("x", "*").replace("×", "*").replace("÷", "/")
            .replace(",", "").replace(" ", "")
        val value = if (s.length in 1..200) runCatching { Parser(s).parse() }.getOrNull() else null
        if (value == null || value.isNaN() || value.isInfinite())
            return bad("यह हिसाब समझ नहीं आया।", "I could not work that out.")
        return ok("जवाब है ${num(value)}", "The answer is ${num(value)}")
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun parse(): Double = sum().also { require(i == s.length) }
        private fun eat(c: Char) = (i < s.length && s[i] == c).also { if (it) i++ }
        private fun sum(): Double {
            var v = product()
            while (true) v = if (eat('+')) v + product() else if (eat('-')) v - product() else return v
        }
        private fun product(): Double {
            var v = unary()
            while (true) v = if (eat('*')) v * unary() else if (eat('/')) v / unary() else return v
        }
        private fun unary(): Double = if (eat('-')) -unary() else power()
        private fun power(): Double {
            var v = if (eat('(')) sum().also { require(eat(')')) } else number()
            while (eat('%')) v /= 100
            return if (eat('^')) v.pow(unary()) else v
        }
        private fun number(): Double {
            val start = i
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) i++
            return s.substring(start, i).toDouble()
        }
    }

    // 2. Unit converter. Each unit: kind and size in that kind's base unit.
    private val units = mapOf(
        "mm" to ("length" to 0.001), "cm" to ("length" to 0.01), "m" to ("length" to 1.0), "km" to ("length" to 1000.0),
        "inch" to ("length" to 0.0254), "foot" to ("length" to 0.3048), "feet" to ("length" to 0.3048), "mile" to ("length" to 1609.344),
        "g" to ("weight" to 1.0), "kg" to ("weight" to 1000.0), "lb" to ("weight" to 453.59237), "tola" to ("weight" to 11.6638),
        "quintal" to ("weight" to 100000.0),
        "sqft" to ("area" to 0.09290304), "sqm" to ("area" to 1.0), "gaj" to ("area" to 0.83612736),
        "acre" to ("area" to 4046.8564224), "hectare" to ("area" to 10000.0),
        "ml" to ("volume" to 0.001), "litre" to ("volume" to 1.0), "gallon" to ("volume" to 3.785411784)
    )

    fun convert(value: Double, from: String, to: String): ActionResult {
        if (value.isNaN() || value.isInfinite()) return bad("संख्या बताइए।", "Tell me the number.")
        val a = id(from)
        val b = id(to)
        val temps = setOf("c", "f")
        val result = if (a in temps && b in temps) {
            if (a == b) value else if (a == "c") value * 9 / 5 + 32 else (value - 32) * 5 / 9
        } else {
            val x = units[a]
            val y = units[b]
            if (x == null || y == null || x.first != y.first)
                return bad("$from को $to में नहीं बदल सकता।", "I cannot convert $from to $to.")
            value * x.second / y.second
        }
        return ok("${num(value)} $a = ${num(result)} $b", "${num(value)} $a = ${num(result)} $b")
    }

    // 3. GST
    fun gst(amount: Double, rate: Double, included: Boolean): ActionResult {
        if (!positive(amount) || rate !in 0.0..100.0) return bad("रकम और GST रेट बताइए।", "Give the amount and GST rate.")
        val base = if (included) amount * 100 / (100 + rate) else amount
        val tax = base * rate / 100
        val text = "Base Rs ${num(base)}, GST Rs ${num(tax)}, total Rs ${num(base + tax)}"
        return ok(text, text)
    }

    // 4. SIP estimate
    fun sip(monthly: Double, yearlyRate: Double, years: Double): ActionResult {
        if (!positive(monthly) || yearlyRate !in 0.0..50.0 || years !in 0.5..60.0)
            return bad("महीने की रकम, रेट और साल बताइए।", "Give monthly amount, yearly rate and years.")
        val n = (years * 12).toInt()
        val r = yearlyRate / 1200
        val total = if (r == 0.0) monthly * n else monthly * ((1 + r).pow(n) - 1) / r * (1 + r)
        val invested = num(monthly * n)
        return ok("निवेश Rs $invested, अनुमानित कीमत Rs ${total.toLong()}। रिटर्न पक्का नहीं होता।",
            "Invested Rs $invested, estimated value Rs ${total.toLong()}. Returns are not guaranteed.")
    }

    // 5. Trip fuel cost
    fun tripCost(km: Double, mileage: Double, price: Double, people: Int): ActionResult {
        if (!positive(km) || !positive(mileage) || !positive(price))
            return bad("दूरी, माइलेज और तेल का भाव बताइए।", "Give distance, mileage and fuel price.")
        val cost = km / mileage * price
        val each = cost / people.coerceAtLeast(1)
        return ok("पेट्रोल खर्च लगभग Rs ${cost.toLong()}, हर एक का Rs ${each.toLong()}",
            "Fuel cost about Rs ${cost.toLong()}, Rs ${each.toLong()} each")
    }

    fun date(text: String): LocalDate? = runCatching {
        val p = text.trim().split("-", "/").map { it.toInt() }
        if (p[0] > 31) LocalDate.of(p[0], p[1], p[2]) else LocalDate.of(p[2], p[1], p[0])
    }.getOrNull()

    // 6. Age
    fun age(birth: String): ActionResult {
        val d = date(birth)
        val today = LocalDate.now()
        if (d == null || d.isAfter(today)) return bad("जन्म तारीख DD-MM-YYYY में बताइए।", "Give the birth date as DD-MM-YYYY.")
        val p = java.time.Period.between(d, today)
        val days = ChronoUnit.DAYS.between(d, today)
        return ok("उम्र ${p.years} साल ${p.months} महीने ${p.days} दिन, कुल $days दिन",
            "Age ${p.years} years ${p.months} months ${p.days} days, $days days in total")
    }

    // 7. Number in words, Indian system
    fun words(n: Long): ActionResult {
        if (n !in 0..999_999_999_999L) return bad("0 से 999999999999 तक की संख्या दीजिए।", "Give a number from 0 to 999999999999.")
        val text = if (n == 0L) "zero" else spell(n)
        return ok(text, text)
    }

    private fun spell(n: Long): String {
        val ones = "|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen".split("|")
        val tens = "||twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety".split("|")
        fun join(head: Long, label: String, rest: Long) = (spell(head) + " " + label + " " + if (rest > 0) spell(rest) else "").trim()
        return when {
            n < 20 -> ones[n.toInt()]
            n < 100 -> (tens[(n / 10).toInt()] + " " + ones[(n % 10).toInt()]).trim()
            n < 1000 -> join(n / 100, "hundred", n % 100)
            n < 100000 -> join(n / 1000, "thousand", n % 1000)
            n < 10000000 -> join(n / 100000, "lakh", n % 100000)
            else -> join(n / 10000000, "crore", n % 10000000)
        }
    }

    // 8. World clock
    private val zones = mapOf(
        "london" to "Europe/London", "new york" to "America/New_York", "california" to "America/Los_Angeles",
        "toronto" to "America/Toronto", "dubai" to "Asia/Dubai", "saudi" to "Asia/Riyadh", "riyadh" to "Asia/Riyadh",
        "singapore" to "Asia/Singapore", "tokyo" to "Asia/Tokyo", "japan" to "Asia/Tokyo", "china" to "Asia/Shanghai",
        "sydney" to "Australia/Sydney", "paris" to "Europe/Paris", "germany" to "Europe/Berlin",
        "moscow" to "Europe/Moscow", "india" to "Asia/Kolkata", "nepal" to "Asia/Kathmandu"
    )

    fun worldTime(place: String): ActionResult {
        val zone = zones[id(place)] ?: return bad("$place का समय मेरी सूची में नहीं है।", "$place is not in my clock list.")
        val t = ZonedDateTime.now(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("h:mm a, d MMM", Locale.US))
        return ok("$place में अभी $t", "It is $t in $place")
    }

    // 9. Strong password: copied, never spoken or sent to the AI
    fun password(length: Int): ActionResult {
        val n = if (length <= 0) 16 else length.coerceIn(8, 64)
        val sets = listOf("abcdefghijkmnpqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "@#$%&*!?")
        val random = SecureRandom()
        val chars = sets.map { it[random.nextInt(it.length)] }.toMutableList()
        val all = sets.joinToString("")
        while (chars.size < n) chars.add(all[random.nextInt(all.length)])
        java.util.Collections.shuffle(chars, random)
        val clip = ClipData.newPlainText("password", chars.joinToString(""))
        if (Build.VERSION.SDK_INT >= 24) clip.description.extras =
            PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        return ok("$n अक्षर का पासवर्ड कॉपी कर दिया।", "A $n character password is copied.")
    }

    // 10. Parking spot
    fun park(spot: String): ActionResult {
        prefs.edit().putString("parking", spot.trim()).apply()
        return ok("पार्किंग याद रख ली: $spot", "Parking saved: $spot")
    }

    fun parked(): ActionResult {
        val spot = prefs.getString("parking", null) ?: return bad("पार्किंग सेव नहीं है।", "No parking spot saved.")
        return ok("गाड़ी यहाँ है: $spot", "Your vehicle is at: $spot")
    }

    // 11. Monthly bills
    private fun dueDate(month: LocalDate, day: Int) = month.withDayOfMonth(day.coerceAtMost(month.lengthOfMonth()))

    @Synchronized
    fun addBill(name: String, amount: Double, day: Int): ActionResult {
        if (name.isBlank() || !positive(amount) || day !in 1..31)
            return bad("बिल का नाम, रकम और तारीख (1-31) बताइए।", "Give bill name, amount and due day (1-31).")
        val today = LocalDate.now()
        val paid = if (dueDate(today, day).isBefore(today)) today.toString().take(7) else ""
        save("bills", load("bills").put(id(name), JSONObject().put("a", amount).put("d", day).put("p", paid)))
        return ok("$name बिल हर महीने $day तारीख के लिए सेव किया।", "Saved $name bill for day $day of each month.")
    }

    fun bills(): ActionResult {
        val all = load("bills")
        val today = LocalDate.now()
        val rows = all.keys().asSequence().map { name ->
            val b = all.getJSONObject(name)
            val month = if (b.optString("p") >= today.toString().take(7)) today.plusMonths(1) else today
            Triple(dueDate(month, b.getInt("d")), name, b.getDouble("a"))
        }.sortedBy { it.first }.toList()
        if (rows.isEmpty()) return ok(
            "Koi bill saved nahi. Ek bill bolo: naam, amount, aur kis din due hai.",
            "No bills saved. Tell me one: the name, the amount, and the day it is due."
        )
        val text = rows.joinToString("; ") {
            "${it.second} Rs ${num(it.third)} on ${it.first}" + if (it.first.isBefore(today)) " (OVERDUE)" else ""
        }
        return ok(text, text)
    }

    @Synchronized
    fun billPaid(name: String): ActionResult {
        val all = load("bills")
        val b = all.optJSONObject(id(name)) ?: return bad("$name बिल नहीं मिला।", "No bill called $name.")
        save("bills", all.put(id(name), b.put("p", LocalDate.now().toString().take(7))))
        return ok("$name इस महीने का भरा हुआ मान लिया।", "Marked $name as paid for this month.")
    }

    @Synchronized
    fun removeBill(name: String): ActionResult {
        val all = load("bills")
        if (all.remove(id(name)) == null) return bad("$name बिल नहीं मिला।", "No bill called $name.")
        save("bills", all)
        return ok("$name बिल हटा दिया।", "Removed the $name bill.")
    }

    // 12. Savings goals: a target sets the goal, an amount adds to it
    @Synchronized
    fun goal(name: String, target: Double, add: Double): ActionResult {
        val all = load("goals")
        if (name.isNotBlank()) {
            val g = all.optJSONObject(id(name)) ?: JSONObject().put("t", 0.0).put("s", 0.0)
            if (positive(target)) g.put("t", target)
            if (g.getDouble("t") <= 0) return bad("पहले $name का target बताइए।", "Set a target for $name first.")
            if (positive(add)) g.put("s", g.getDouble("s") + add)
            save("goals", all.put(id(name), g))
        }
        val text = all.keys().asSequence().joinToString("; ") {
            val g = all.getJSONObject(it)
            val s = g.getDouble("s")
            val t = g.getDouble("t")
            "$it: Rs ${num(s)} of ${num(t)} (${(s * 100 / t).toInt()}%)"
        }
        return if (text.isEmpty()) ok("कोई goal नहीं है।", "No savings goals yet.") else ok(text, text)
    }

    // 13. Attendance: status is present, absent or empty (report only)
    @Synchronized
    fun attendance(subject: String, status: String): ActionResult {
        val all = load("attendance")
        if (subject.isNotBlank() && (status == "present" || status == "absent")) {
            val a = all.optJSONObject(id(subject)) ?: JSONObject().put("p", 0).put("n", 0)
            a.put("n", a.getInt("n") + 1)
            if (status == "present") a.put("p", a.getInt("p") + 1)
            save("attendance", all.put(id(subject), a))
        }
        val text = all.keys().asSequence().joinToString("; ") {
            val a = all.getJSONObject(it)
            val p = a.getInt("p")
            val n = a.getInt("n")
            val advice = if (p * 4 >= n * 3) "can miss ${floor(p / 0.75 - n).toInt()}"
            else "attend next ${ceil((0.75 * n - p) / 0.25).toInt()}"
            "$it: $p/$n = ${p * 100 / n}%, $advice (75% rule)"
        }
        return if (text.isEmpty()) ok("अभी कोई attendance नहीं है।", "No attendance yet.") else ok(text, text)
    }

    // 14. Focus / study timer with a daily total
    @Synchronized
    fun focus(action: String): ActionResult {
        val now = System.currentTimeMillis()
        val key = "focus_" + LocalDate.now()
        val start = prefs.getLong("focus_start", 0L)
        var total = prefs.getInt(key, 0)
        when (action.lowercase()) {
            "start" -> {
                if (start == 0L) prefs.edit().putLong("focus_start", now).apply()
                return ok("Focus शुरू। पढ़ाई करो!", "Focus session started.")
            }
            "stop" -> {
                if (start == 0L) return bad("Focus चालू नहीं है।", "No focus session is running.")
                val minutes = ((now - start) / 60000).toInt()
                total += minutes
                prefs.edit().remove("focus_start").putInt(key, total).apply()
                return ok("$minutes मिनट पूरे। आज कुल $total मिनट।", "$minutes minutes done. $total minutes today.")
            }
            else -> return ok("आज कुल $total मिनट focus।", "$total focus minutes today.")
        }
    }
}
