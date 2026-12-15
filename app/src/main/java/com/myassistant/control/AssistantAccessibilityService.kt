package com.myassistant.control

import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.myassistant.assist.AssistOverlayActivity
import com.myassistant.wake.WakeService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.myassistant.App
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AssistantAccessibilityService : AccessibilityService() {
    companion object {
        var instance: AssistantAccessibilityService? = null
            private set
    }

    /** The last app, other than us, that came to the front. */
    var lastPackage: String = ""
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var longPressed = false
    private var swallowingVolume = false
    private val app get() = application as App
    private val longPress = Runnable {
        longPressed = true
        app.requestStop()
    }

    override fun onServiceConnected() {
        instance = this
        app.overlayHost.sync()
        scope.launch { app.settings.settings.collect { showBubble(it.floatingBubble) } }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bubble: View? = null

    /** A small draggable button over every app: tap to talk, tap again to stop. */
    private fun showBubble(show: Boolean) {
        val wm = getSystemService(WindowManager::class.java)
        if (!show) {
            bubble?.let { runCatching { wm.removeView(it) } }
            bubble = null
            return
        }
        if (bubble != null) return
        val density = resources.displayMetrics.density
        val size = (60 * density).toInt()
        val params = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = (180 * density).toInt()
        }
        // A plain dark button with a mic, and a small cross in the corner that closes it.
        val view = FrameLayout(this)
        val button = ImageView(this).apply {
            setImageResource(com.myassistant.R.drawable.ic_mic)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (13 * density).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF1C1C1C.toInt())
                setStroke((1.5f * density).toInt(), 0x66FFFFFF)
            }
            alpha = 0.95f
            contentDescription = "Mevora"
        }
        val buttonSize = (48 * density).toInt()
        view.addView(button, FrameLayout.LayoutParams(buttonSize, buttonSize, Gravity.BOTTOM or Gravity.START))
        val cross = TextView(this).apply {
            text = "\u00D7"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF111111.toInt())
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFFFFFFF.toInt()) }
            contentDescription = "Close the floating button"
            setOnClickListener {
                scope.launch { app.settings.update { it.copy(floatingBubble = false) } }
            }
        }
        val crossSize = (22 * density).toInt()
        view.addView(cross, FrameLayout.LayoutParams(crossSize, crossSize, Gravity.TOP or Gravity.END))
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        button.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; dragged = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) + abs(dy) > 12 * density) dragged = true
                    if (dragged) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragged) {
                    if (app.taskActive) app.requestStop()
                    else startActivity(
                        Intent(this, AssistOverlayActivity::class.java)
                            .setAction(WakeService.ACTION_LISTEN)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            true
        }
        runCatching { wm.addView(view, params) }.onSuccess { bubble = view }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val name = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && name != packageName &&
            name != "com.android.systemui"
        ) {
            lastPackage = name
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        scope.cancel()
        showBubble(false)
        app.overlayHost.detach()
        instance = null
        super.onDestroy()
    }

    /** Volume-down long press stops the current task. A short press still lowers the volume. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount > 0) return swallowingVolume
            if (!app.taskActive) return false
            swallowingVolume = true
            longPressed = false
            handler.postDelayed(longPress, 600)
            return true
        }
        if (!swallowingVolume) return false
        swallowingVolume = false
        handler.removeCallbacks(longPress)
        if (!longPressed) {
            getSystemService(AudioManager::class.java)
                .adjustSuggestedStreamVolume(AudioManager.ADJUST_LOWER, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
        }
        return true
    }

    /**
     * Status line, question or STOP chip on the colourful assistant screen. The old plain banner is gone:
     * [com.myassistant.visual.OverlayHost] now draws the glow and the card over any app, using this service.
     */
    fun showOverlay(message: String, onAnswer: ((Boolean) -> Unit)? = null) {
        val visual = app.visual
        if (onAnswer != null) {
            visual.showQuestion(message, { onAnswer(true) }, { onAnswer(false) })
        } else {
            visual.setStatusLine(message)
            visual.setStopChip(true)
        }
    }

    fun hideOverlay() {
        app.visual.setStatusLine("")
        app.visual.setStopChip(false)
    }

    /** Package of the window the owner is looking at now, or null when it cannot be told. */
    fun frontPackage(): String? = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    private var lastShot = 0L

    /**
     * A small JPEG of what is on the screen now (Android 11+), for the realtime assistant. The longest side is
     * [maxSide] pixels. Returns null when the phone refuses (too soon after the last one, protected screen, old Android).
     * The caller decides whether the app in front may be shown at all.
     */
    suspend fun screenshotJpeg(maxSide: Int = 768, quality: Int = 60): ByteArray? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return null
        // Android allows about one screenshot a second.
        val wait = 1_000L - (System.currentTimeMillis() - lastShot)
        if (wait > 0) kotlinx.coroutines.delay(wait)
        lastShot = System.currentTimeMillis()
        val shot: android.accessibilityservice.AccessibilityService.ScreenshotResult = suspendCancellableCoroutine { cont ->
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    if (cont.isActive) cont.resume(screenshot) else screenshot.hardwareBuffer.close()
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) cont.resumeWith(Result.failure(IllegalStateException("screenshot error $errorCode")))
                }
            })
        }
        return try {
            val hardware = android.graphics.Bitmap.wrapHardwareBuffer(shot.hardwareBuffer, shot.colorSpace) ?: return null
            val soft = hardware.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            hardware.recycle()
            val scale = maxSide.toFloat() / maxOf(soft.width, soft.height)
            val small = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(
                soft, (soft.width * scale).toInt().coerceAtLeast(1), (soft.height * scale).toInt().coerceAtLeast(1), true
            ).also { if (it !== soft) soft.recycle() } else soft
            val out = java.io.ByteArrayOutputStream()
            small.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)
            small.recycle()
            out.toByteArray()
        } catch (e: Exception) {
            null
        } finally {
            shot.hardwareBuffer.close()
        }
    }

    suspend fun gesture(path: Path, durationMs: Long): Boolean = suspendCancellableCoroutine { cont ->
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val accepted = dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null
        )
        if (!accepted && cont.isActive) cont.resume(false)
    }
}
