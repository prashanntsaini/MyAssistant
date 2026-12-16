package com.myassistant.visual

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.myassistant.data.InAppGlow

/**
 * The same glow and glass popup, inside our own app (used while the app is on screen, and as the fallback when
 * neither the accessibility overlay nor "Display over other apps" is available). Added on top of the
 * activity's content; it never takes a touch except on the card's buttons.
 *
 * With [allowFade] the glow and card show only for the first two seconds of a session (Settings > Look > Inside the app),
 * then the normal app screen takes over. A Yes/No question always shows, so a call or message can still be confirmed.
 */
class InAppVisualLayout(
    context: Context,
    private val visual: AssistantVisual,
    private val allowFade: Boolean = false
) : FrameLayout(context) {
    private val glow = GlowView(context, visual)
    private val card = CardView(context, visual)
    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    /** When the current session began, or 0 while nothing is going on. */
    private var activeSince = 0L
    private val recheck = Runnable { applyVisibility() }
    private val endSession = Runnable { activeSince = 0L; applyVisibility() }
    private val listener = AssistantVisual.Listener { onVisualChanged() }

    init {
        addView(glow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // A safe default (below the status bar) until the real insets arrive.
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ).apply { topMargin = (8 * density).toInt() + (24 * density).toInt() }
        addView(card, params)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val p = card.layoutParams as FrameLayout.LayoutParams
            p.topMargin = bars.top + (8 * density).toInt()
            card.layoutParams = p
            card.setSideInsets(bars.left, bars.right)
            insets
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
        visual.addListener(listener)
        onVisualChanged()
    }

    override fun onDetachedFromWindow() {
        visual.removeListener(listener)
        handler.removeCallbacks(recheck)
        handler.removeCallbacks(endSession)
        super.onDetachedFromWindow()
    }

    private fun onVisualChanged() {
        if (!allowFade) return
        val active = visual.state != VisualState.IDLE || visual.question != null
        if (active) {
            handler.removeCallbacks(endSession)
            if (activeSince == 0L) activeSince = SystemClock.uptimeMillis()
        } else if (activeSince != 0L) {
            // Short pauses between phases do not start a new session; a real end does.
            handler.removeCallbacks(endSession)
            handler.postDelayed(endSession, 1500)
        }
        applyVisibility()
    }

    private fun applyVisibility() {
        handler.removeCallbacks(recheck)
        val mode = visual.inAppGlow
        val show = when {
            !allowFade || mode == InAppGlow.ALWAYS || visual.isPreviewing -> true
            visual.question != null -> true
            activeSince == 0L -> true
            mode == InAppGlow.OFF -> false
            else -> {
                val left = BRIEF_MS - (SystemClock.uptimeMillis() - activeSince)
                if (left > 0) handler.postDelayed(recheck, left)
                left > 0
            }
        }
        val wanted = if (show) View.VISIBLE else View.GONE
        if (visibility != wanted) visibility = wanted
    }

    private companion object {
        const val BRIEF_MS = 2000L
    }
}
