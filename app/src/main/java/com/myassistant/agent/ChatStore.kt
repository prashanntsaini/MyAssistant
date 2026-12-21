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
    class Item(val command: String, val reply: String, val actions: List<String>, val at: Long, val sid: String = LEGACY)

    /** One saved conversation, for the list on the side of the chat screen. */
    class Session(val id: String, val title: String, val lastAt: Long, val count: Int)

    private val items = ArrayList<Item>()

    init {
        val loaded = runCatching {
            if (file.exists()) {
                val array = JSONArray(file.readText())
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val actions = o.optJSONArray("a")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                    items.add(Item(o.getString("c"), o.getString("r"), actions, o.optLong("t"), o.optString("s", LEGACY).ifBlank { LEGACY }))
                }
            }
        }
        // A damaged file is kept aside, so the next save cannot wipe the old chats for good.
        if (loaded.isFailure) runCatching { file.copyTo(File(file.parentFile, file.name + ".bad"), overwrite = true) }
    }

    @Synchronized fun all(): List<Item> = items.toList()

    @Synchronized fun count(): Int = items.size

    /** Every conversation, newest first. Each is named after its first message. */
    @Synchronized fun sessions(): List<Session> =
        items.groupBy { it.sid }.map { (id, list) ->
            val first = list.minByOrNull { it.at } ?: list.first()
            val title = first.command.trim().replace(Regex("\\s+"), " ").take(60).ifEmpty { "New chat" }
            Session(id, title, list.maxOf { it.at }, list.size)
        }.sortedByDescending { it.lastAt }

    /** The messages of one conversation, oldest first. */
    @Synchronized fun itemsOf(sid: String): List<Item> = items.filter { it.sid == sid }.sortedBy { it.at }

    @Synchronized fun deleteSession(sid: String) {
        if (items.removeAll { it.sid == sid }) save()
    }

    @Synchronized fun add(command: String, reply: String, actions: List<String>, at: Long, sid: String = LEGACY) {
        items.add(Item(command, reply, actions, at, sid))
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
                    JSONObject().put("c", it.command).put("r", it.reply).put("t", it.at).put("s", it.sid)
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

    companion object {
        const val LEGACY = "older"
        private const val MAX_ITEMS = 1000
    }
}
