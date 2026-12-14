package com.myassistant.device

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Time capsules, promises and the decision journal. Kept on the phone. */
class SpecialStore(context: Context) {
    private val prefs = context.getSharedPreferences("special", Context.MODE_PRIVATE)

    fun list(kind: String): List<JSONObject> {
        val a = JSONArray(prefs.getString(kind, "[]") ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun write(kind: String, items: List<JSONObject>) = prefs.edit().putString(kind, JSONArray(items).toString()).apply()

    fun add(kind: String, text: String, days: Int) = write(
        kind, list(kind) + JSONObject().put("text", text.trim()).put("due", LocalDate.now().plusDays(days.toLong()).toString())
    )

    /** True once the item's date has arrived. */
    fun due(item: JSONObject) = !LocalDate.parse(item.getString("due")).isAfter(LocalDate.now())

    fun remove(kind: String, index: Int) = write(kind, list(kind).filterIndexed { i, _ -> i != index })

    /** Records whether a decision turned out well. */
    fun judge(index: Int, good: Boolean) = write("decision", list("decision").mapIndexed { i, o -> if (i == index) o.put("good", good) else o })

    fun score(): String {
        val judged = list("decision").filter { it.has("good") }
        if (judged.isEmpty()) return "No decision reviewed yet."
        val good = judged.count { it.getBoolean("good") }
        return "$good of ${judged.size} decisions turned out well (${good * 100 / judged.size}%)."
    }

    var hourly: Double
        get() = prefs.getString("hourly", null)?.toDoubleOrNull() ?: 0.0
        set(value) = prefs.edit().putString("hourly", value.toString()).apply()
}
