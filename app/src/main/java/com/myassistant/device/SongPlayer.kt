package com.myassistant.device

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.myassistant.actions.ActionResult
import com.myassistant.control.UiController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Song ka naam bolo, bas bajna chahiye." One call: pick the app (learned, or named in the sentence), start the song,
 * check that sound really started, and if not, press play. Then learn the real title for next time.
 */
class SongPlayer(
    private val context: Context,
    private val media: MediaTools,
    private val ui: UiController,
    val brain: MusicBrain
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val audio get() = context.getSystemService(AudioManager::class.java)

    /** The app the last successful play really used ("spotify", "youtube", "ytmusic", "spotify_web"). Live uses it to say bye after a video. */
    @Volatile var lastApp: String = ""
        private set

    @Volatile private var waiting: Pair<String, Long>? = null

    /** The song we asked "where?" about, if this short reply names an app (within one minute). */
    fun answer(reply: String): Pair<String, String>? {
        val (song, at) = waiting ?: return null
        val app = brain.explicitApp(reply) ?: return null
        if (reply.split(" ").size > 5 || System.currentTimeMillis() - at > 60_000) return null
        waiting = null
        return song to if (app == "ytmusic") "youtube music" else app
    }

    suspend fun play(song: String, app: String): ActionResult {
        val said = song.trim()
        if (said.isEmpty()) return ActionResult(false, "Which song should I play?")
        if (brain.explicitApp(app) == null) {
            waiting = said to System.currentTimeMillis()
            return ActionResult(false, "YouTube, Spotify ya YouTube Music, kis par chalau?")
        }
        waiting = null
        val plan = brain.resolve(said, app)
        var used = plan.app
        // Only the app the owner chose, and success only when its player confirms it.
        val pkg = packages.getValue(if (plan.app == "youtube" || plan.app == "ytmusic") plan.app else "spotify")
        val before = runCatching { session(pkg)?.let(::title) }.getOrNull()
        val opened = when (plan.app) {
            "youtube" -> ui.playYoutubeVideo(plan.query)
            "ytmusic" -> media.play(plan.query, "youtube music")
            else -> media.play(plan.query, "spotify")
        }
        val result = if (opened.ok) confirm(pkg, plan.query, before) else opened
        if (result.ok) {
            lastApp = used
            // Spotify web is remembered as Spotify: the owner asked for Spotify, the browser was only the way.
            val remembered = if (used == "spotify_web") "spotify" else used
            brain.record(said, remembered)
            if (used != "spotify_web") scope.launch { learnTitle(said, remembered) }
        }
        return result
    }

    private fun session(pkg: String) = context.getSystemService(MediaSessionManager::class.java)
        ?.getActiveSessions(ComponentName(context, AssistantNotificationListener::class.java))
        ?.firstOrNull { it.packageName == pkg }

    private fun title(c: android.media.session.MediaController) =
        c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()

    /** Playing means: this app's player is in PLAYING state with a new title, or one that matches the request. */
    private suspend fun confirm(pkg: String, query: String, before: String?): ActionResult {
        if (runCatching { session(pkg) }.isFailure)
            return ActionResult(false, "App khol diya, par gaana chala ya nahi ye check nahi kar sakta. Notification access on kijiye.")
        val words = query.lowercase().split(" ").filter { it.length > 2 }
        for (i in 1..24) {
            delay(250)
            val c = runCatching { session(pkg) }.getOrNull()
            val now = c?.let(::title).orEmpty()
            val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing && now.isNotBlank() && (now != before || words.any { now.lowercase().contains(it) }))
                return ActionResult(true, "Playing $now.")
            // Opened on the song but paused: press play once through the player itself.
            if (i == 12 && c != null && now != before) c.transportControls.play()
        }
        return ActionResult(false, "App khula, par gaana start nahi hua.")
    }

    private val packages = mapOf(
        "spotify" to "com.spotify.music",
        "youtube" to "com.google.android.youtube",
        "ytmusic" to "com.google.android.apps.youtube.music"
    )

    /** Reads what the player says it is playing and teaches it to the music memory. */
    private suspend fun learnTitle(said: String, app: String) {
        delay(3000)
        runCatching {
            val manager = context.getSystemService(MediaSessionManager::class.java) ?: return
            val listener = ComponentName(context, AssistantNotificationListener::class.java)
            val pkg = packages[app]
            val session = manager.getActiveSessions(listener)
                .firstOrNull { (pkg == null || it.packageName == pkg) && it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: return
            val meta = session.metadata ?: return
            val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
            brain.learnTitle(said, listOf(title, artist).filter { it.isNotBlank() }.joinToString(" "))
        }
    }
}
