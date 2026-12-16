package com.myassistant.visual

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max

/**
 * The assistant popup: a floating glass panel at the TOP of the screen (the same one inside our app and over
 * every other app). A round colourful orb, the assistant's name and what it is doing, the words (what you say
 * or the reply), a round Stop button, Yes / No when it asks, and a "Talk or type" box so you can switch between
 * voice and typing at any time. There is no bar at the bottom.
 *
 * Only the panel takes touches; the glow behind it never does, so the app underneath stays usable.
 */
class CardView(context: Context, private val visual: AssistantVisual) : FrameLayout(context) {

    /** Set by the overlay host: the screen size or rotation changed, so the window must be placed again. */
    var onConfigChanged: (() -> Unit)? = null

    /** Set by the overlay host: true while the typing box needs the keyboard (the window must become focusable). */
    var onKeyboard: ((Boolean) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val blurOn = GlassBlur.supported(context)
    private val ease = PathInterpolator(0.16f, 1f, 0.3f, 1f)
    private val imm = context.getSystemService(InputMethodManager::class.java)

    private val orb = AssistantOrbView(context, visual)

    private val nameText = TextView(context).apply {
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val statusText = TextView(context).apply {
        textSize = 12.5f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val nameColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        addView(nameText)
        addView(statusText)
    }
    private val stopButton = roundButton("■", 13f, "Stop") { visual.requestStop() }

    private val topRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(orb, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(nameColumn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) })
        addView(stopButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8) })
    }

    /** What the owner said. Always above the reply, never replaced by it. */
    private val heard = TextView(context).apply {
        textSize = 13f
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(6), dp(8), dp(6), 0)
    }

    /** The reply, or the yes/no question. Bigger than the owner's line. */
    private val body = TextView(context).apply {
        textSize = 17f
        maxLines = 4
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(6), dp(4), dp(6), dp(2))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private val yes = pill("Yes", Color.rgb(46, 98, 255)) { visual.answerYes() }
    private val no = pill("No", Color.argb(0xB0, 90, 90, 100)) { visual.answerNo() }
    private val buttons = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(2))
        val lp = { LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4); marginEnd = dp(4) } }
        addView(yes, lp())
        addView(no, lp())
        visibility = View.GONE
    }

    /** "Talk or type": type a command while it listens or works. */
    private val input = EditText(context).apply {
        hint = "Type"
        textSize = 15f
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        imeOptions = EditorInfo.IME_ACTION_SEND
        background = null
        setPadding(dp(14), 0, dp(6), 0)
        setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { send(); true } else false
        }
        setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                // Over other apps the window is not focusable until the keyboard is wanted.
                onKeyboard?.invoke(true)
                v.postDelayed({
                    v.requestFocus()
                    imm?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                }, 90)
            }
            false
        }
    }
    private val sendButton = roundButton("↑", 16f, "Send") { send() }
    private val inputRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, dp(5), 0)
        addView(input, LinearLayout.LayoutParams(0, dp(42), 1f))
        addView(sendButton, LinearLayout.LayoutParams(dp(32), dp(32)))
    }
    private val inputHolder = FrameLayout(context).apply {
        setPadding(0, dp(2), 0, 0)
        addView(inputRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    private val box = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setPadding(dp(12), dp(8), dp(12), dp(10))
        addView(topRow)
        addView(heard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(buttons)
        addView(inputHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6) })
    }

    private var shown = false
    private var lastDark: Boolean? = null
    private val listener = AssistantVisual.Listener { update() }

    init {
        setPadding(dp(12), 0, dp(12), 0)
        clipChildren = false
        clipToPadding = false
        addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun dp(value: Int): Int = (value * d).toInt()

    private fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        closeKeyboard()
        visual.submitTyped(text)
    }

    private fun closeKeyboard() {
        imm?.hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
        onKeyboard?.invoke(false)
    }

    /** The frosted glass: a translucent tint, a soft light sheen on top and a thin bright rim. */
    private fun glass(dark: Boolean): Drawable {
        val radius = 32f * d
        val top = if (dark) Color.argb(if (blurOn) 0x8C else 0xEA, 0x2A, 0x2A, 0x34)
        else Color.argb(if (blurOn) 0xB4 else 0xF4, 0xFF, 0xFF, 0xFF)
        val bottom = if (dark) Color.argb(if (blurOn) 0x70 else 0xE4, 0x12, 0x12, 0x1A)
        else Color.argb(if (blurOn) 0x98 else 0xF0, 0xEE, 0xEE, 0xF4)
        val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = radius
            setStroke(
                max(1, (1.2f * d).toInt()),
                if (dark) Color.argb(0x7A, 255, 255, 255) else Color.argb(0x40, 40, 50, 90)
            )
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(if (dark) 0x30 else 0x80, 255, 255, 255), Color.argb(0, 255, 255, 255))
        ).apply { cornerRadius = radius }
        return LayerDrawable(arrayOf(base, sheen))
    }

    private fun pill(label: String, color: Int, onTap: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(11), dp(20), dp(11))
        background = GradientDrawable().apply {
            cornerRadius = 28f * d
            setColor(color)
            setStroke(max(1, d.toInt()), Color.argb(0x66, 255, 255, 255))
        }
        isClickable = true
        contentDescription = label
        setOnClickListener { onTap() }
    }

    private fun roundButton(symbol: String, size: Float, description: String, onTap: () -> Unit): TextView = TextView(context).apply {
        text = symbol
        textSize = size
        gravity = Gravity.CENTER
        isClickable = true
        contentDescription = description
        setOnClickListener { onTap() }
    }

    /** Keeps the panel clear of display cutouts and side bars (landscape). */
    fun setSideInsets(left: Int, right: Int) {
        setPadding(max(left, dp(12)), 0, max(right, dp(12)), 0)
    }

    private fun stateLabel(): String = when (visual.state) {
        VisualState.LISTENING -> "Listening"
        VisualState.THINKING -> "Working"
        VisualState.SPEAKING -> "Speaking"
        VisualState.CONFIRMING -> "Waiting for your answer"
        VisualState.ERROR -> "Stopped"
        VisualState.IDLE -> ""
    }

    private fun update() {
        val dark = VisualColors.isDark(context, visual.theme)
        if (lastDark != dark) {
            lastDark = dark
            box.background = glass(dark)
            stopButton.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(196, 54, 54))
            }
            stopButton.setTextColor(Color.WHITE)
            sendButton.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (dark) Color.WHITE else Color.rgb(20, 22, 34))
            }
            inputRow.background = GradientDrawable().apply {
                cornerRadius = 24f * d
                setColor(if (dark) Color.argb(0x26, 255, 255, 255) else Color.argb(0x16, 20, 24, 50))
            }
        }
        val main = if (dark) Color.WHITE else Color.rgb(20, 22, 34)
        val soft = if (dark) Color.argb(0xC0, 255, 255, 255) else Color.argb(0xB0, 20, 22, 34)
        nameText.setTextColor(main)
        statusText.setTextColor(soft)
        heard.setTextColor(soft)
        sendButton.setTextColor(if (dark) Color.rgb(20, 22, 34) else Color.WHITE)
        input.setTextColor(main)
        input.setHintTextColor(soft)

        val q = visual.question
        val state = visual.state
        val busy = visual.handsBusy && q == null
        nameText.text = visual.name
        statusText.text = when {
            busy -> "On your screen"
            visual.statusLine.isNotEmpty() -> visual.statusLine
            else -> stateLabel()
        }

        val owner = if (!visual.showWords || busy || q != null) "" else visual.userLine
        val words = when {
            busy -> ""
            q != null -> q
            !visual.showWords -> ""
            else -> visual.text
        }
        heard.text = owner
        heard.visibility = if (owner.isEmpty()) View.GONE else View.VISIBLE
        body.text = words
        body.visibility = if (words.isEmpty()) View.GONE else View.VISIBLE
        body.setTextColor(main)
        body.setTypeface(null, if (q != null) Typeface.BOLD else Typeface.NORMAL)

        buttons.visibility = if (q != null) View.VISIBLE else View.GONE
        // One surface: words while speaking or working, the type box only while listening.
        val showInput = q == null && !busy && state == VisualState.LISTENING
        inputHolder.visibility = if (showInput) View.VISIBLE else View.GONE
        input.hint = if (owner.isEmpty()) "Type" else ""

        val show = (state != VisualState.IDLE && state != VisualState.ERROR) || q != null || visual.stopChip
        if (show && !shown) {
            shown = true
            box.animate().cancel()
            box.visibility = View.VISIBLE
            box.alpha = 0f
            box.translationY = -48f * d
            box.scaleX = 0.92f
            box.scaleY = 0.92f
            box.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(460).setInterpolator(ease).start()
        } else if (!show && shown) {
            shown = false
            closeKeyboard()
            box.animate().cancel()
            box.animate().alpha(0f).translationY(-28f * d).scaleX(0.94f).scaleY(0.94f)
                .setDuration(300).setInterpolator(ease)
                .withEndAction { if (!shown) box.visibility = View.GONE }.start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        visual.addListener(listener)
        lastDark = null
        update()
    }

    override fun onDetachedFromWindow() {
        visual.removeListener(listener)
        box.animate().cancel()
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        lastDark = null
        update()
        onConfigChanged?.invoke()
    }
}
