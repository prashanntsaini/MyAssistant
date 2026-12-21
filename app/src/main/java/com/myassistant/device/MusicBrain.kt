package com.myassistant.device

import android.content.Context
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * The phone's own memory of songs. Learns from every play, on the phone, with no internet:
 * - which app you like for a song (Spotify or YouTube),
 * - the real title (read from the player after it starts), so a misheard "ve mahi" becomes "Ve Maahi - Arijit Singh" next time,
 * - how often you play it, so "mera favourite gaana" and "wahi gaana phir se" work.
 * One play is enough to learn.
 */
class MusicBrain(context: Context) {
    private val prefs = context.getSharedPreferences("music_brain", Context.MODE_PRIVATE)

    class Song(val key: String, var title: String, var app: String, var count: Int, var last: Long)
    class Plan(val query: String, val app: String, val known: Boolean)

    fun norm(s: String): String =
        s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun load(): MutableMap<String, Song> {
        val out = linkedMapOf<String, Song>()
        val raw = prefs.getString("songs", null) ?: return out
        runCatching {
            val o = JSONObject(raw)
            for (k in o.keys()) {
                val s = o.getJSONObject(k)
                out[k] = Song(k, s.optString("title", k), s.optString("app", "spotify"), s.optInt("count", 1), s.optLong("last", 0))
            }
        }
        return out
    }

    private fun save(m: Map<String, Song>) {
        val o = JSONObject()
        m.values.sortedWith(compareByDescending<Song> { it.count }.thenByDescending { it.last }).take(300).forEach { s ->
            o.put(s.key, JSONObject().put("title", s.title).put("app", s.app).put("count", s.count).put("last", s.last))
        }
        prefs.edit().putString("songs", o.toString()).apply()
    }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** App named in the sentence: "youtube", "ytmusic", "spotify", or null when the owner did not say. */
    fun explicitApp(word: String): String? {
        val w = word.lowercase(Locale.ROOT)
        return when {
            w == "ytmusic" || (w.contains("youtube") && w.contains("music")) -> "ytmusic"
            w.contains("youtube") || w.contains("you tube") || w.contains("यूट्यूब") || w == "yt" -> "youtube"
            w.contains("spotify") || w.contains("स्पॉटिफ") -> "spotify"
            else -> null
        }
    }

    /** What to search for and where, using everything learned so far. */
    fun resolve(song: String, appWord: String): Plan {
        val key = norm(song)
        val songs = load()
        var hit = songs[key]
        if (hit == null && key.length >= 5) {
            val limit = if (key.length >= 10) 2 else 1
            hit = songs.values
                .filter { abs(it.key.length - key.length) <= limit }
                .map { it to distance(it.key, key) }
                .filter { it.second <= limit }
                .minByOrNull { it.second }?.first
        }
        val app = explicitApp(appWord) ?: hit?.app ?: prefs.getString("last_app", null) ?: "spotify"
        val query = hit?.title?.takeIf { it.isNotBlank() } ?: song.trim()
        return Plan(query, app, hit != null)
    }

    /** A play worked: remember the song, the app and when. */
    fun record(song: String, app: String) {
        val key = norm(song)
        if (key.isEmpty()) return
        val songs = load()
        val s = songs.getOrPut(key) { Song(key, song.trim(), app, 0, 0) }
        s.count += 1
        s.app = app
        s.last = System.currentTimeMillis()
        save(songs)
        prefs.edit().putString("last_app", app).putString("last_key", key).apply()
    }

    /** The real title read from the player. Saved under what was said and under the title itself. */
    fun learnTitle(song: String, title: String) {
        val key = norm(song)
        val clean = title.trim()
        if (key.isEmpty() || clean.length < 2 || clean.equals("advertisement", ignoreCase = true)) return
        val songs = load()
        val s = songs[key] ?: return
        s.title = clean
        val titleKey = norm(clean)
        if (titleKey.isNotEmpty() && titleKey !in songs) songs[titleKey] = Song(titleKey, clean, s.app, s.count, s.last)
        save(songs)
    }

    fun last(): Song? = load()[prefs.getString("last_key", null)]

    fun favorite(): Song? = load().values.maxWithOrNull(compareBy<Song> { it.count }.thenBy { it.last })

    /** The owner said "nahi, galat": forget the title we guessed for the last song, so the next search uses their own words. */
    fun undoLast(): Boolean {
        val songs = load()
        val s = songs[prefs.getString("last_key", null)] ?: return false
        s.title = s.key
        save(songs)
        return true
    }

    fun summary(): String {
        val top = load().values.sortedByDescending { it.count }.take(5)
        if (top.isEmpty()) return "No songs learned yet."
        return "Songs I know: " + top.joinToString("; ") { "${it.title} (${it.count}x, ${it.app})" }
    }

    fun clear() { prefs.edit().clear().apply() }
}
