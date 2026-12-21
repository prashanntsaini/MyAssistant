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

    suspend fun play(song: String, app: String): ActionResult {
        val said = song.trim()
        if (said.isEmpty()) return ActionResult(false, "Which song should I play?")
        val plan = brain.resolve(said, app)
        var used = plan.app
        val result = when (plan.app) {
            "youtube" -> {
                val r = ui.playYoutubeVideo(plan.query)
                if (r.ok) r else {
                    // The YouTube app could not be driven (not allowed, not installed, no results): YouTube Music instead.
                    used = "ytmusic"
                    media.play(plan.query, "youtube music")
                }
            }
            "ytmusic" -> media.play(plan.query, "youtube music")
            else -> playSpotify(plan.query)
        }
        if (result.ok) {
            brain.record(said, used)
            scope.launch { learnTitle(said, used) }
        }
        return result
    }

    private suspend fun playSpotify(query: String): ActionResult {
        val r = media.play(query, "spotify")
        if (!r.ok) return r
        if (waitForSound(2600)) return r
        // Spotify opened but nothing is playing yet: press its play button.
        val tap = ui.appAction("play")
        return if (tap.ok) ActionResult(true, "Playing $query.") else r
    }

    private suspend fun waitForSound(ms: Long): Boolean {
        var waited = 0L
        while (waited < ms) {
            if (audio?.isMusicActive == true) return true
            delay(200)
            waited += 200
        }
        return audio?.isMusicActive == true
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
