package com.myassistant.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Every chat on the screen, saved on the phone (chats.json in the app's private folder).
 * It comes back after the app is closed, restarted, or the phone is switched off.
 * Up to 1,000 chats are kept; the oldest go first. Nothing here is sent anywhere.
 */
class ChatStore(private val file: File) {
    class Item(val command: String, val reply: String, val actions: List<String>, val at: Long)

    private val items = ArrayList<Item>()

    init {
        runCatching {
            if (file.exists()) {
                val array = JSONArray(file.readText())
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val actions = o.optJSONArray("a")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                    items.add(Item(o.getString("c"), o.getString("r"), actions, o.optLong("t")))
                }
            }
        }
    }

    @Synchronized fun all(): List<Item> = items.toList()

    @Synchronized fun count(): Int = items.size

    @Synchronized fun add(command: String, reply: String, actions: List<String>, at: Long) {
        items.add(Item(command, reply, actions, at))
        while (items.size > MAX_ITEMS) items.removeAt(0)
        save()
    }

    @Synchronized fun clear() {
        items.clear()
        save()
    }

    private fun save() {
        runCatching {
            val array = JSONArray()
            items.forEach {
                array.put(
                    JSONObject().put("c", it.command).put("r", it.reply).put("t", it.at)
                        .put("a", JSONArray(it.actions))
                )
            }
            // Written to a side file first, so a crash in the middle never leaves a broken chat file.
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(array.toString())
                tmp.delete()
            }
        }
    }

    private companion object {
        const val MAX_ITEMS = 1000
    }
}
