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
import kotlin.math.hypot
import android.graphics.Color
import android.view.HapticFeedbackConstants
import com.myassistant.visual.AssistantOrbView
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.myassistant.App
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AssistantAccessibilityService : AccessibilityService() {
    companion object {
        const val YOUTUBE = "com.google.android.youtube"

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

    /** The "drag here to close" target that appears while the floating button is long-pressed. */
    private var closeTarget: View? = null

    /**
     * The floating button: a small colourful orb over every app. Tap = talk (tap again = stop).
     * Drag = move (it settles on the nearest side). Long press = a round X appears at the bottom, like
     * picture-in-picture; drag the orb onto the X and let go to remove it. It never goes away by itself,
     * and tapping anywhere else does nothing to it.
     */
    private fun showBubble(show: Boolean) {
        val wm = getSystemService(WindowManager::class.java)
        if (!show) {
            hideCloseTarget(wm)
            bubble?.let { runCatching { wm.removeView(it) } }
            bubble = null
            return
        }
        if (bubble != null) return
        val density = resources.displayMetrics.density
        val size = (64 * density).toInt()
        val params = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size
            y = (180 * density).toInt()
        }
        val view = AssistantOrbView(this, app.visual).apply {
            contentDescription = "Assistant"
            elevation = 6 * density
        }

        val slop = 10 * density
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        var holding = false      // long press happened: the close target is up
        var overTarget = false
        val loc = IntArray(2)
        var originX = 0          // screen position minus window position (status bar etc.)
        var originY = 0
        var targetX = 0f         // centre of the close target on screen
        var targetY = 0f

        val longPressTask = Runnable {
            holding = true
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            view.animate().scaleX(1.18f).scaleY(1.18f).setDuration(140).start()
            showCloseTarget(wm)
        }

        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    dragged = false; holding = false; overTarget = false
                    v.getLocationOnScreen(loc)
                    originX = loc[0] - params.x
                    originY = loc[1] - params.y
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    handler.postDelayed(longPressTask, 450)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragged && abs(dx) + abs(dy) > slop) {
                        dragged = true
                        if (!holding) handler.removeCallbacks(longPressTask)
                    }
                    if (dragged) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        if (holding) {
                            // The X is placed by the system a moment after it is added: read where it ended up.
                            val c = closeTarget
                            if (c != null && c.width > 0) {
                                c.getLocationOnScreen(loc)
                                targetX = loc[0] + c.width / 2f
                                targetY = loc[1] + c.height / 2f
                            }
                            val cx = params.x + originX + size / 2f
                            val cy = params.y + originY + size / 2f
                            val near = targetX > 0f && hypot(cx - targetX, cy - targetY) < 80 * density
                            if (near && !overTarget) {
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                closeTarget?.animate()?.scaleX(1.25f)?.scaleY(1.25f)?.setDuration(120)?.start()
                            } else if (!near && overTarget) {
                                closeTarget?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(120)?.start()
                            }
                            overTarget = near
                            if (near) {
                                // Pulled in by the X.
                                params.x = (targetX - originX - size / 2f).toInt()
                                params.y = (targetY - originY - size / 2f).toInt()
                            }
                        }
                        runCatching { wm.updateViewLayout(v, params) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressTask)
                    val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                    if (holding) {
                        hideCloseTarget(wm)
                        if (overTarget && !cancelled) {
                            v.animate().scaleX(0f).scaleY(0f).alpha(0f).setDuration(180).withEndAction {
                                scope.launch { app.settings.update { it.copy(floatingBubble = false) } }
                            }.start()
                        } else {
                            v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                            snapToSide(wm, v, params, size)
                        }
                    } else {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                        if (dragged) {
                            snapToSide(wm, v, params, size)
                        } else if (!cancelled) {
                            v.performClick()
                            if (app.taskActive) app.requestStop()
                            else startActivity(
                                Intent(this, AssistOverlayActivity::class.java)
                                    .setAction(WakeService.ACTION_LISTEN)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            }
            true
        }
        runCatching { wm.addView(view, params) }.onSuccess { bubble = view }
    }

    /** Lets the button glide to the nearest left or right edge after it is moved. */
    private fun snapToSide(wm: WindowManager, view: View, params: WindowManager.LayoutParams, size: Int) {
        val screen = resources.displayMetrics
        val endX = if (params.x + size / 2 < screen.widthPixels / 2) 0 else screen.widthPixels - size
        val endY = params.y.coerceIn(0, screen.heightPixels - size)
        val startX = params.x
        val startY = params.y
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                params.x = (startX + (endX - startX) * f).toInt()
                params.y = (startY + (endY - startY) * f).toInt()
                runCatching { wm.updateViewLayout(view, params) }
            }
            start()
        }
    }

    /** A round dark X at the bottom centre, with a soft rim. Never takes touches. */
    private fun showCloseTarget(wm: WindowManager): View {
        closeTarget?.let { return it }
        val density = resources.displayMetrics.density
        val size = (68 * density).toInt()
        val x = TextView(this).apply {
            text = "×"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xCC1A1A22.toInt())
                setStroke((2 * density).toInt(), 0x88FFFFFF.toInt())
            }
            alpha = 0f
            scaleX = 0.6f
            scaleY = 0.6f
        }
        val lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (56 * density).toInt()
        }
        runCatching { wm.addView(x, lp) }.onSuccess {
            closeTarget = x
            x.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
        }
        return x
    }

    private fun hideCloseTarget(wm: WindowManager) {
        val c = closeTarget ?: return
        closeTarget = null
        c.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(140)
            .withEndAction { runCatching { wm.removeView(c) } }.start()
    }

    /**
     * Shows a short pulsing ring where the assistant is about to tap, so you can see what it is doing
     * (it never takes touches). Safe to call from any thread.
     */
    fun showTapRing(x: Float, y: Float) {
        handler.post {
            val wm = getSystemService(WindowManager::class.java)
            val density = resources.displayMetrics.density
            val size = (84 * density).toInt()
            val ring = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x2200D6FF)
                    setStroke((3 * density).toInt(), 0xFF3B7BFF.toInt())
                }
                scaleX = 1.6f; scaleY = 1.6f; alpha = 0f
            }
            val lp = WindowManager.LayoutParams(
                size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = (x - size / 2f).toInt()
                this.y = (y - size / 2f).toInt()
            }
            if (runCatching { wm.addView(ring, lp) }.isFailure) return@post
            ring.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).withEndAction {
                ring.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(380).withEndAction {
                    runCatching { wm.removeView(ring) }
                }.start()
            }.start()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val name = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && name != packageName &&
            name != "com.android.systemui"
        ) {
            lastPackage = name
        }
        // YouTube: skip video ads by itself, without being asked. Only the YouTube app, only while Mevora is on.
        if (name == YOUTUBE && (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) && app.latestSettings.enabled
        ) {
            scheduleAdCheck()
        }
    }

    // ------------------------------------------------------------------ YouTube ads

    private var adCheckQueued = false
    private var lastAdCheck = 0L
    private var lastAdSkip = 0L
    private val adCheck = Runnable {
        adCheckQueued = false
        lastAdCheck = android.os.SystemClock.uptimeMillis()
        runCatching { skipAdNow() }
    }

    /** Looks for the Skip button at most about three times a second, however often YouTube redraws. */
    private fun scheduleAdCheck() {
        if (adCheckQueued) return
        adCheckQueued = true
        val wait = (300L - (android.os.SystemClock.uptimeMillis() - lastAdCheck)).coerceAtLeast(40L)
        handler.postDelayed(adCheck, wait)
    }

    private val skipLabel = Regex("(?i)^\\s*skip( ads?)?\\s*$|विज्ञापन छोड़ें|ऐड छोड़ें|^\\s*छोड़ें\\s*$")
    private val adLabel = Regex("(?i)^ad\\s*[·•:|]|^ad \\d+ of \\d+|\\bad will end\\b|\\bvisit advertiser\\b|विज्ञापन")

    private fun labelOf(n: AccessibilityNodeInfo): String =
        (n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString()).orEmpty()

    /** The visible Skip button of a YouTube video ad, or null. */
    private fun findSkip(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (id in listOf("skip_ad_button", "skip_button", "ad_skip_button")) {
            root.findAccessibilityNodeInfosByViewId("$YOUTUBE:id/$id")?.firstOrNull { it.isVisibleToUser }?.let { return it }
        }
        for (word in listOf("Skip", "छोड़ें")) {
            root.findAccessibilityNodeInfosByText(word)?.firstOrNull { it.isVisibleToUser && skipLabel.containsMatchIn(labelOf(it)) }
                ?.let { return it }
        }
        return null
    }

    /** True while a video ad (not a normal video) is on screen. */
    fun adOnScreen(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != YOUTUBE) return false
        if (findSkip(root) != null) return true
        return root.findAccessibilityNodeInfosByText("Ad")?.any { it.isVisibleToUser && adLabel.containsMatchIn(labelOf(it)) } == true
    }

    /** Taps the Skip button of a YouTube ad if there is one on screen now. True when it was tapped. */
    fun skipAdNow(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastAdSkip < 1_200) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != YOUTUBE) return false
        val skip = findSkip(root) ?: return false
        var target: AccessibilityNodeInfo? = skip
        var hops = 0
        while (target != null && !target.isClickable && hops < 4) { target = target.parent; hops++ }
        var done = target?.isClickable == true && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!done) {
            val r = android.graphics.Rect().also { skip.getBoundsInScreen(it) }
            val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
            dispatchGesture(
                GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build(), null, null
            )
            done = true
        }
        lastAdSkip = now
        return done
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
        val shot: android.accessibilityservice.AccessibilityService.ScreenshotResult = try {
            suspendCancellableCoroutine { cont ->
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    if (cont.isActive) cont.resume(screenshot) else screenshot.hardwareBuffer.close()
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) cont.resumeWith(Result.failure(IllegalStateException("screenshot error $errorCode")))
                }
            })
        }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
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
