package com.myassistant.agent

import org.json.JSONArray
import java.io.File

/** Recent exchanges, saved on the phone so they survive an app restart, and shared by every model. */
class ChatHistory(private val file: File? = null) {
    private val items = ArrayDeque<Pair<String, String>>()

    init {
        runCatching {
            val a = JSONArray(file!!.readText())
            for (i in 0 until a.length()) a.getJSONArray(i).let { items.addLast(it.getString(0) to it.getString(1)) }
        }
    }

    fun all(): List<Pair<String, String>> = items.toList()

    /** What goes to the model: the last 4 exchanges in full, older ones shortened, so every request is smaller and faster. [keep] limits how many exchanges are sent at all (Turbo sends fewer). */
    fun forModel(keep: Int = Int.MAX_VALUE): List<Pair<String, String>> {
        val list = items.toList().takeLast(keep.coerceAtLeast(1))
        return list.mapIndexed { i, (user, assistant) ->
            if (i >= list.size - 4) user to assistant
            else user.take(500) to (if (assistant.length > 450) assistant.take(450) + "..." else assistant)
        }
    }

    fun add(command: String, reply: String) {
        items.addLast(Attachment.strip(command) to reply)
        // Capped by count and size so free models are not overloaded.
        while (items.size > 60 || (items.size > 1 && items.sumOf { it.first.length + it.second.length } > 40_000)) items.removeFirst()
        save()
    }

    fun clear() {
        items.clear()
        save()
    }

    private fun save() {
        runCatching { file?.writeText(JSONArray(items.map { JSONArray().put(it.first).put(it.second) }).toString()) }
    }
}
