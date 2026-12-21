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
            else -> {
                val r = playSpotify(plan.query)
                if (r.ok) r else {
                    // Spotify app missing or stuck: Spotify Web Player in the browser, then YouTube as the last way.
                    val web = ui.playSpotifyWeb(plan.query)
                    if (web.ok) { used = "spotify_web"; web }
                    else {
                        val yt = ui.playYoutubeVideo(plan.query)
                        if (yt.ok) { used = "youtube"; yt } else r
                    }
                }
            }
        }
        if (result.ok) {
            lastApp = used
            // Spotify web is remembered as Spotify: the owner asked for Spotify, the browser was only the way.
            val remembered = if (used == "spotify_web") "spotify" else used
            brain.record(said, remembered)
            if (used != "spotify_web") scope.launch { learnTitle(said, remembered) }
        }
        return result
    }

    /**
     * Starts the song and does not give up while the app is still waking up: wait for sound, press Play a few times,
     * then check again. Spotify sometimes opens on the song but stays paused, or shows a banner first.
     */
    private suspend fun playSpotify(query: String): ActionResult {
        val r = media.play(query, "spotify")
        if (!r.ok) return r
        if (waitForSound(3200)) return r
        for (attempt in 0 until 3) {
            // Spotify opened but nothing is playing yet: press its play button, then listen again.
            val tap = ui.appAction("play")
            if (waitForSound(if (tap.ok) 2200 else 1200)) return ActionResult(true, "Playing $query.")
            if (!tap.ok) delay(700)
        }
        return if (audio?.isMusicActive == true) ActionResult(true, "Playing $query.")
        else ActionResult(false, "Spotify opened but the song did not start.")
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
