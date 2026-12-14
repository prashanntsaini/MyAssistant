package com.myassistant.control

import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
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
        scope.launch { app.settings.settings.collect { showBubble(it.handsFree) } }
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
        val size = (52 * density).toInt()
        val params = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = (180 * density).toInt()
        }
        val view = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF4285F4.toInt(), 0xFF9B59F5.toInt(), 0xFFFF6BB5.toInt())
            ).apply { shape = GradientDrawable.OVAL }
            alpha = 0.9f
            contentDescription = "Mevora"
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        view.setOnTouchListener { v, e ->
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
                        runCatching { wm.updateViewLayout(v, params) }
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
