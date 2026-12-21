package com.myassistant.data

import android.content.Context
import com.myassistant.actions.ContactMatcher
import com.myassistant.control.UiPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * One person in Mevora's own contact book (Settings > Contacts).
 * Unlike the phone's contacts it also holds the chat handles the assistant needs to message someone:
 * Instagram username, WhatsApp number, Telegram username or number.
 */
data class BookContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val nickname: String = "",
    val instagram: String = "",
    val whatsapp: String = "",
    val mobile: String = "",
    val telegram: String = "",
    /** Other ways the owner has said this name (learned after a successful message). */
    val aliases: List<String> = emptyList()
) {
    fun names(): List<String> = (listOf(name, nickname) + aliases).filter { it.isNotBlank() }

    /** What to pass to send_message for [app], or "" when this person has no handle for it. */
    fun handleFor(app: String): String = when (app) {
        "instagram" -> instagram
        "telegram" -> telegram.ifBlank { mobile }
        "whatsapp" -> whatsapp.ifBlank { mobile }
        else -> ""
    }

    fun summary(): String = listOfNotNull(
        instagram.takeIf { it.isNotBlank() }?.let { "IG @$it" },
        whatsapp.takeIf { it.isNotBlank() }?.let { "WA $it" },
        mobile.takeIf { it.isNotBlank() }?.let { "Mob $it" },
        telegram.takeIf { it.isNotBlank() }?.let { "TG $it" }
    ).joinToString("  \u2022  ")
}

sealed interface BookMatch {
    data class One(val contact: BookContact, val score: Double) : BookMatch
    data class Many(val contacts: List<BookContact>) : BookMatch
    data object None : BookMatch
}

/** The owner's contact book. Stored in the app's private folder; one shared copy for the screen and the assistant. */
object ContactBook {
    private val state = MutableStateFlow<List<BookContact>>(emptyList())
    val all: StateFlow<List<BookContact>> get() = state

    private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        file = File(context.applicationContext.filesDir, "contact_book.json")
        state.value = load(file!!)
    }

    // ---- editing ----

    /** Adds the contact, or replaces the one with the same id. Handles are cleaned first. */
    @Synchronized
    fun save(contact: BookContact) {
        val clean = clean(contact)
        if (clean.name.isBlank()) return
        val list = state.value.toMutableList()
        val at = list.indexOfFirst { it.id == clean.id }
        if (at >= 0) list[at] = clean else list.add(clean)
        publish(list)
    }

    @Synchronized
    fun delete(id: String) = publish(state.value.filterNot { it.id == id })

    @Synchronized
    fun clear() = publish(emptyList())

    /** Remembers that the owner also calls this person [spoken], so next time it matches at once. */
    @Synchronized
    fun learnAlias(id: String, spoken: String) {
        val said = spoken.trim()
        val current = state.value.firstOrNull { it.id == id } ?: return
        if (said.isEmpty() || said.length > 30) return
        if (current.names().any { it.equals(said, ignoreCase = true) }) return
        if (current.aliases.size >= 8) return
        save(current.copy(aliases = current.aliases + said))
    }

    data class MergeResult(val added: Int, val updated: Int)

    /**
     * Adds imported people. Someone already in the book (same phone number, or same name) is not duplicated:
     * only the fields that were empty are filled, so nothing the owner typed is overwritten.
     */
    @Synchronized
    fun merge(imported: List<BookContact>): MergeResult {
        val list = state.value.toMutableList()
        var added = 0
        var updated = 0
        for (raw in imported) {
            val incoming = clean(raw)
            if (incoming.name.isBlank()) continue
            val at = list.indexOfFirst { same(it, incoming) }
            if (at < 0) {
                list.add(incoming)
                added++
            } else {
                val old = list[at]
                val filled = old.copy(
                    nickname = old.nickname.ifBlank { incoming.nickname },
                    instagram = old.instagram.ifBlank { incoming.instagram },
                    whatsapp = old.whatsapp.ifBlank { incoming.whatsapp },
                    mobile = old.mobile.ifBlank { incoming.mobile },
                    telegram = old.telegram.ifBlank { incoming.telegram }
                )
                if (filled != old) {
                    list[at] = filled
                    updated++
                }
            }
        }
        publish(list)
        return MergeResult(added, updated)
    }

    // ---- finding ----

    /** The person the owner meant, from a spoken or typed name, nickname or learned alias. */
    fun find(query: String, among: List<BookContact> = state.value): BookMatch {
        val scored = among
            .map { c -> c to (c.names().maxOfOrNull { ContactMatcher.score(query, it) } ?: 0.0) }
            .filter { it.second >= 0.75 }
            .sortedByDescending { it.second }
        if (scored.isEmpty()) return BookMatch.None
        val top = scored.first()
        val rivals = scored.drop(1).filter { it.second >= top.second - 0.04 }
        return if (rivals.isEmpty()) BookMatch.One(top.first, top.second)
        else BookMatch.Many((listOf(top) + rivals).map { it.first }.take(4))
    }

    // ---- cleaning ----

    /** "@name", "instagram.com/name/" and "https://t.me/name" all become "name". */
    fun handle(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        s = s.substringBefore('?').substringBefore('#')
        val m = Regex("(?i)(?:instagram\\.com|instagr\\.am|t\\.me|telegram\\.me)/(?:@)?([A-Za-z0-9._-]+)").find(s)
        if (m != null) s = m.groupValues[1]
        s = s.removePrefix("@").trim().trimEnd('/')
        return if (UiPolicy.isUsername(s)) s else ""
    }

    /** A phone number kept as the owner typed it, minus spaces and punctuation. Letters mean it is not a number. */
    fun number(raw: String): String {
        val s = raw.trim()
        if (s.any { it.isLetter() }) return ""
        val cleaned = s.filter { it.isDigit() || it == '+' }
        return if (cleaned.count { it.isDigit() } in 7..15) cleaned else ""
    }

    private fun telegramField(raw: String): String {
        val asNumber = number(raw)
        return if (asNumber.isNotEmpty()) asNumber else handle(raw)
    }

    private fun clean(c: BookContact) = c.copy(
        name = c.name.trim(),
        nickname = c.nickname.trim(),
        instagram = handle(c.instagram),
        whatsapp = number(c.whatsapp),
        mobile = number(c.mobile),
        telegram = telegramField(c.telegram),
        aliases = c.aliases.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    )

    private fun last10(n: String) = n.filter { it.isDigit() }.takeLast(10)

    private fun same(a: BookContact, b: BookContact): Boolean {
        val an = listOf(a.mobile, a.whatsapp).map(::last10).filter { it.length >= 7 }
        val bn = listOf(b.mobile, b.whatsapp).map(::last10).filter { it.length >= 7 }
        if (an.any { it in bn }) return true
        if (a.instagram.isNotEmpty() && a.instagram.equals(b.instagram, ignoreCase = true)) return true
        return a.name.trim().equals(b.name.trim(), ignoreCase = true)
    }

    // ---- storage ----

    private fun publish(list: List<BookContact>) {
        val sorted = list.sortedBy { it.name.lowercase() }
        state.value = sorted
        file?.let { write(it, sorted) }
    }

    private fun write(target: File, list: List<BookContact>) {
        runCatching {
            val array = JSONArray()
            list.forEach { c ->
                array.put(
                    JSONObject()
                        .put("id", c.id).put("name", c.name).put("nickname", c.nickname)
                        .put("instagram", c.instagram).put("whatsapp", c.whatsapp).put("mobile", c.mobile)
                        .put("telegram", c.telegram).put("aliases", JSONArray(c.aliases))
                )
            }
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeText(array.toString())
            if (!temp.renameTo(target)) {
                target.writeText(array.toString())
                temp.delete()
            }
        }
    }

    private fun load(source: File): List<BookContact> = runCatching {
        if (!source.exists()) return emptyList()
        val array = JSONArray(source.readText())
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            val aliases = o.optJSONArray("aliases")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
            BookContact(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = name,
                nickname = o.optString("nickname"),
                instagram = o.optString("instagram"),
                whatsapp = o.optString("whatsapp"),
                mobile = o.optString("mobile"),
                telegram = o.optString("telegram"),
                aliases = aliases
            )
        }.sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())
}
