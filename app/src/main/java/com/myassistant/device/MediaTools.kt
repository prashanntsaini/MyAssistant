package com.myassistant.device

import android.app.SearchManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.myassistant.actions.ActionResult
import com.myassistant.agent.Attachment

/** Simple photo edits and playing a song in a music app. */
class MediaTools(private val context: Context) {
    /** The photo the owner attached, if any. */
    @Volatile var photo: Uri? = null

    fun edit(operation: String, format: String): ActionResult {
        val uri = photo ?: return ActionResult(false, "Ask the owner to add a photo with Add file first.")
        if (Build.VERSION.SDK_INT < 29) return ActionResult(false, "Photo editing needs Android 10 or newer.")
        val source = Attachment.loadBitmap(context, uri)
        val result = when (operation) {
            "rotate" -> Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(90f) }, true)
            "mirror" -> Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { preScale(-1f, 1f) }, true)
            "square" -> minOf(source.width, source.height).let {
                Bitmap.createBitmap(source, (source.width - it) / 2, (source.height - it) / 2, it, it)
            }
            "half_size" -> Bitmap.createScaledBitmap(source, maxOf(source.width / 2, 1), maxOf(source.height / 2, 1), true)
            "black_white" -> filtered(source, ColorMatrix().apply { setSaturation(0f) })
            "brighter" -> filtered(source, shift(30f))
            "darker" -> filtered(source, shift(-30f))
            "convert" -> source
            else -> return ActionResult(false, "Unknown edit.")
        }
        val png = format.equals("png", ignoreCase = true)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "mevora_${System.currentTimeMillis()}." + if (png) "png" else "jpg")
            put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mevora")
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return ActionResult(false, "Could not save the photo.")
        resolver.openOutputStream(target)?.use {
            result.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
        } ?: return ActionResult(false, "Could not save the photo.")
        photo = target
        return ActionResult(true, "Saved a new copy in Pictures/Mevora. The original is unchanged.")
    }

    private fun shift(by: Float) = ColorMatrix(floatArrayOf(
        1f, 0f, 0f, 0f, by, 0f, 1f, 0f, 0f, by, 0f, 0f, 1f, 0f, by, 0f, 0f, 0f, 1f, 0f
    ))

    private fun filtered(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(source, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
        return out
    }

    /**
     * Plays a song on Spotify (or YouTube Music) in one go.
     * 1) If the music app is already running and notification access is on, the request goes straight to its
     *    media session, so the song starts in the background and the screen stays where it is.
     * 2) Otherwise the music app is asked to play it with one search intent.
     */
    fun play(song: String, app: String): ActionResult {
        val query = song.trim()
        if (query.isEmpty()) return ActionResult(false, "Which song should I play?")
        val pkg = if (app.contains("youtube", ignoreCase = true)) "com.google.android.apps.youtube.music" else "com.spotify.music"
        if (playInBackground(pkg, query)) return ActionResult(true, "Playing $query.")
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(pkg)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return runCatching {
            context.startActivity(intent)
            ActionResult(true, "Playing $query.")
        }.getOrElse { ActionResult(false, "That music app is not available. Use youtube_search instead.") }
    }

    private fun playInBackground(pkg: String, query: String): Boolean = runCatching {
        val manager = context.getSystemService(android.media.session.MediaSessionManager::class.java) ?: return false
        val listener = android.content.ComponentName(context, AssistantNotificationListener::class.java)
        val session = manager.getActiveSessions(listener).firstOrNull { it.packageName == pkg } ?: return false
        session.transportControls.playFromSearch(query, android.os.Bundle())
        true
    }.getOrDefault(false)
}
