package com.myassistant.device

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.myassistant.actions.ActionResult
import com.myassistant.data.Lang
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.pow

/** Second set of offline helpers: study, home and money. */
class MoreTools(private val context: Context, private val smart: SmartTools) {
    private val prefs = context.getSharedPreferences("more", Context.MODE_PRIVATE)

    private fun ok(hi: String, en: String = hi) = ActionResult(true, Lang.pick(hi, en))
    private fun bad(hi: String, en: String) = ActionResult(false, Lang.pick(hi, en))
    private fun money(v: Double) = String.format(Locale.US, "%.2f", v).removeSuffix(".00")
    private fun load(key: String) = JSONObject(prefs.getString(key, "{}") ?: "{}")
    private fun save(key: String, o: JSONObject) = prefs.edit().putString(key, o.toString()).apply()
    private fun id(name: String) = name.trim().lowercase()

    private fun allSaved() = smart.saved() + prefs.all

    fun search(query: String): ActionResult {
        val q = id(query)
        if (q.length < 2) return bad("क्या ढूँढना है?", "What should I look for?")
        val hits = allSaved().filter { "${it.key} ${it.value}".lowercase().contains(q) }
        return if (hits.isEmpty()) bad("$query नहीं मिला।", "Nothing saved matches $query.")
            else ok(hits.entries.joinToString("; ") { "${it.key}: ${it.value.toString().take(200)}" })
    }

    fun backupText() = JSONObject(allSaved()).toString(2)

    fun setEmergency(name: String, number: String) {
        prefs.edit().putString("sos_name", name).putString("sos_number", number).apply()
    }

    fun emergencyNumber() = prefs.getString("sos_number", null)

    fun discount(price: Double, percent: Double): ActionResult {
        if (!(price > 0) || price.isInfinite() || percent !in 0.0..100.0) return bad("कीमत और discount बताइए।", "Give price and discount percent.")
        val off = price * percent / 100
        return ok("Rs ${money(price - off)} देने होंगे, Rs ${money(off)} की बचत।", "You pay Rs ${money(price - off)} and save Rs ${money(off)}.")
    }

    /** FD style estimate, compounded every quarter. */
    fun interest(amount: Double, rate: Double, years: Double): ActionResult {
        if (!(amount > 0) || amount.isInfinite() || rate !in 0.0..50.0 || !(years > 0) || years > 60)
            return bad("रकम, ब्याज दर और साल बताइए।", "Give amount, yearly rate and years.")
        val total = amount * (1 + rate / 400).pow(4 * years)
        return ok("अनुमानित रकम Rs ${money(total)}, ब्याज Rs ${money(total - amount)}",
            "Estimated amount Rs ${money(total)}, interest Rs ${money(total - amount)}")
    }

    /** marks: comma separated scores, each out of maximum. */
    fun percentage(marks: String, maximum: Double): ActionResult {
        val list = marks.split(",", " ").filter { it.isNotBlank() }.map { it.toDoubleOrNull() ?: -1.0 }
        if (list.isEmpty() || !(maximum > 0) || list.any { it !in 0.0..maximum })
            return bad("Marks और full marks सही बताइए।", "Give valid marks and full marks.")
        val percent = list.sum() * 100 / (maximum * list.size)
        return ok("कुल ${money(list.sum())}/${money(maximum * list.size)}, ${money(percent)}%",
            "Total ${money(list.sum())}/${money(maximum * list.size)}, ${money(percent)}%")
    }

    /** Milk diary: litres adds to today, rate sets the price per litre. Reports this month. */
    @Synchronized
    fun milk(litres: Double, rate: Double): ActionResult {
        if (rate > 0 && !rate.isInfinite()) prefs.edit().putString("milk_rate", rate.toString()).apply()
        val all = load("milk")
        val today = LocalDate.now().toString()
        if (litres > 0 && litres <= 100) save("milk", all.put(today, all.optDouble(today, 0.0) + litres))
        val total = all.keys().asSequence().filter { it.startsWith(today.take(7)) }.sumOf { all.getDouble(it) }
        val price = prefs.getString("milk_rate", null)?.toDoubleOrNull()
        val bill = if (price == null) "" else ", Rs ${money(total * price)}"
        return ok("इस महीने दूध ${money(total)} लीटर$bill", "Milk this month: ${money(total)} litres$bill")
    }

    /** Class timetable: with a subject it adds, without it reads that day. */
    @Synchronized
    fun timetable(day: String, subject: String): ActionResult {
        val key = if (day.isBlank() || id(day) == "today") LocalDate.now().dayOfWeek.name.lowercase()
            else if (id(day) == "tomorrow") LocalDate.now().plusDays(1).dayOfWeek.name.lowercase() else id(day)
        if (java.time.DayOfWeek.values().none { it.name.lowercase() == key }) return bad("दिन का नाम बताइए।", "Name the weekday.")
        val all = load("timetable")
        val classes = all.optJSONArray(key) ?: JSONArray()
        if (subject.isNotBlank()) save("timetable", all.put(key, classes.put(subject.trim())))
        val text = (0 until classes.length()).joinToString("; ") { classes.getString(it) }
        return if (text.isEmpty()) ok(
            "$key ko koi class saved nahi. Subject bolo, main add kar dunga.",
            "No classes saved for $key. Say the subject and I will add it."
        ) else ok("$key: $text")
    }

    /** Flashcards: question and answer adds; neither asks a random one. */
    @Synchronized
    fun flashcard(question: String, answer: String): ActionResult {
        val all = load("cards")
        if (question.isNotBlank() && answer.isNotBlank()) {
            save("cards", all.put(question.trim(), answer.trim()))
            return ok("Card सेव हो गया।", "Card saved.")
        }
        if (question.isNotBlank()) {
            val a = all.optString(question.trim())
            return if (a.isEmpty()) bad("यह card नहीं मिला।", "Card not found.") else ok("जवाब: $a", "Answer: $a")
        }
        val keys = all.keys().asSequence().toList()
        if (keys.isEmpty()) return bad("कोई card नहीं है।", "No cards yet.")
        val q = keys.random()
        prefs.edit().putString("last_card", q).apply()
        return ok("सवाल: $q", "Question: $q")
    }

    fun lastCard() = prefs.getString("last_card", "") ?: ""

    /** Where a thing is kept: with a place it saves, without it finds. */
    @Synchronized
    fun thing(name: String, place: String): ActionResult {
        if (name.isBlank()) return bad("चीज़ का नाम बताइए।", "Name the thing.")
        val all = load("things")
        if (place.isNotBlank()) {
            save("things", all.put(id(name), place.trim()))
            return ok("याद रखा: $name, $place", "Saved: $name is at $place")
        }
        val found = all.optString(id(name))
        return if (found.isEmpty()) bad("$name की जगह सेव नहीं है।", "I have no place saved for $name.")
            else ok("$name: $found")
    }

    /** When something was last done, e.g. AC service. */
    @Synchronized
    fun lastDone(task: String, done: Boolean): ActionResult {
        if (task.isBlank()) return bad("काम का नाम बताइए।", "Name the task.")
        val all = load("done")
        if (done) {
            save("done", all.put(id(task), LocalDate.now().toString()))
            return ok("$task आज की तारीख पर दर्ज किया।", "Logged $task for today.")
        }
        val date = all.optString(id(task))
        if (date.isEmpty()) return bad("$task का रिकॉर्ड नहीं है।", "No record of $task.")
        val days = ChronoUnit.DAYS.between(LocalDate.parse(date), LocalDate.now())
        return ok("$task $days दिन पहले, $date को।", "$task was $days days ago, on $date.")
    }

    /** Warranty: with a date it saves the expiry, without it lists all. */
    @Synchronized
    fun warranty(item: String, expiry: String): ActionResult {
        val all = load("warranty")
        if (item.isNotBlank() && expiry.isNotBlank()) {
            val d = smart.date(expiry) ?: return bad("तारीख DD-MM-YYYY में बताइए।", "Give the date as DD-MM-YYYY.")
            save("warranty", all.put(id(item), d.toString()))
        }
        val today = LocalDate.now()
        val text = all.keys().asSequence().sortedBy { all.getString(it) }.joinToString("; ") {
            val left = ChronoUnit.DAYS.between(today, LocalDate.parse(all.getString(it)))
            "$it: ${all.getString(it)} " + if (left < 0) "(expired)" else "($left days left)"
        }
        return if (text.isEmpty()) ok(
            "Koi warranty saved nahi. Item aur expiry date bolo.",
            "No warranties saved. Tell me the item and the expiry date."
        ) else ok(text)
    }

    /** Flashes SOS with the torch, twice. The torch is always left off. */
    suspend fun sos(): ActionResult {
        val camera = context.getSystemService(CameraManager::class.java)
        try {
            val torch = camera.cameraIdList.firstOrNull {
                camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return bad("इस फ़ोन में torch नहीं है।", "This phone has no torch.")
            try {
                repeat(2) {
                    for (length in listOf(1, 1, 1, 3, 3, 3, 1, 1, 1)) {
                        camera.setTorchMode(torch, true)
                        delay(200L * length)
                        camera.setTorchMode(torch, false)
                        delay(200L)
                    }
                    delay(1200L)
                }
            } finally {
                camera.setTorchMode(torch, false)
            }
        } catch (e: CameraAccessException) {
            return bad("Torch अभी इस्तेमाल नहीं हो पा रही।", "The torch is not available right now.")
        }
        return ok("SOS flash कर दिया।", "SOS flashed.")
    }

    /** kind: timetable (name is the day), card, thing, warranty or milk (name is yyyy-MM-dd). */
    @Synchronized
    fun delete(kind: String, name: String): ActionResult {
        val store = mapOf("timetable" to "timetable", "card" to "cards", "thing" to "things",
            "warranty" to "warranty", "milk" to "milk")[id(kind)] ?: return bad("क्या हटाना है?", "What should I delete?")
        val all = load(store)
        val key = if (store == "cards" || store == "milk") name.trim() else id(name)
        if (all.remove(key) == null) return bad("$name नहीं मिला।", "$name was not found.")
        save(store, all)
        return ok("$name हटा दिया।", "Deleted $name.")
    }
}
