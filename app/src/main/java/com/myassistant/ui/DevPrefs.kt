package com.myassistant.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/*
 * Developer options customisation. Every value here is saved on the phone (the "startup" preferences, keys
 * starting with "dev_") and is a Compose state, so changing a switch changes the app at once, with no restart.
 */

class BoolPref(private val key: String, private val def: Boolean) {
    private val state = mutableStateOf(def)
    var value: Boolean
        get() = state.value
        set(v) { state.value = v; DevPrefs.store?.edit()?.putBoolean(key, v)?.apply() }
    internal fun load(sp: SharedPreferences) { state.value = sp.getBoolean(key, def) }
    internal fun reset() { value = def }
}

class IntPref(private val key: String, private val def: Int) {
    private val state = mutableStateOf(def)
    var value: Int
        get() = state.value
        set(v) { state.value = v; DevPrefs.store?.edit()?.putInt(key, v)?.apply() }
    internal fun load(sp: SharedPreferences) { state.value = sp.getInt(key, def) }
    internal fun reset() { value = def }
}

class FloatPref(private val key: String, private val def: Float) {
    private val state = mutableStateOf(def)
    var value: Float
        get() = state.value
        set(v) { state.value = v; DevPrefs.store?.edit()?.putFloat(key, v)?.apply() }
    internal fun load(sp: SharedPreferences) { state.value = sp.getFloat(key, def) }
    internal fun reset() { value = def }
}

/** One accent colour choice. [base] is null for the original Aurora blue and violet. */
class Accent(val name: String, val base: Color?)

object DevPrefs {
    internal var store: SharedPreferences? = null

    // ---- Look (1 to 9) ----
    /** 1. Accent colour: buttons, switches, sliders, your message bubbles. */
    val accent = IntPref("dev_accent", 0)
    /** 2. App theme: 0 follow phone, 1 light, 2 dark. */
    val themeMode = IntPref("dev_theme_mode", 0)
    /** 3. Pure black background in dark mode (off gives a soft dark grey). */
    val pureBlack = BoolPref("dev_pure_black", true)
    /** 4. Corner roundness of buttons, cards and dialogs: 0 sharp, 1 normal, 2 round. */
    val corners = IntPref("dev_corners", 1)
    /** 5. Text size of the whole app. */
    val textScale = FloatPref("dev_text_scale", 1f)
    /** 6. Display size: makes everything (text, buttons, spacing) bigger or smaller. */
    val uiScale = FloatPref("dev_ui_scale", 1f)
    /** 7. Font style: 0 default, 1 serif, 2 monospace, 3 cursive. */
    val fontStyle = IntPref("dev_font_style", 0)
    /** 8. Bold text everywhere. */
    val boldText = BoolPref("dev_bold_text", false)
    /** 9. Space between lines in replies. */
    val lineSpacing = FloatPref("dev_line_spacing", 1f)

    // ---- Motion (10 to 14) ----
    /** 10. Rise-and-fade animations when things appear. */
    val animations = BoolPref("dev_animations", true)
    /** 11. Buttons shrink a little when pressed. */
    val pressBounce = BoolPref("dev_press_bounce", true)
    /** 12. Slow pulse on the mic button. */
    val breathing = BoolPref("dev_breathing", true)
    /** 13. Orb spin: 0 still, 1 normal, 2 fast. */
    val orbSpeed = IntPref("dev_orb_speed", 1)
    /** 14. Size of the big orb on the empty chat screen. */
    val orbScale = FloatPref("dev_orb_scale", 1f)

    // ---- Chat (15 to 20) ----
    /** 15. Typing speed of replies: 0 slow, 1 normal, 2 fast, 3 instant. */
    val typingSpeed = IntPref("dev_typing_speed", 1)
    /** 16. The chat scrolls down by itself to the newest message. */
    val autoScroll = BoolPref("dev_auto_scroll", true)
    /** 17. Text size inside chat messages only. */
    val chatTextScale = FloatPref("dev_chat_text_scale", 1f)
    /** 18. A small tap vibration when a message is sent. */
    val sendHaptic = BoolPref("dev_send_haptic", false)
    /** 19. Widest your message bubble may get, in dp. */
    val bubbleWidth = IntPref("dev_bubble_width", 300)
    /** 20. Copy, share, thumbs and read-aloud buttons under replies. */
    val replyButtons = BoolPref("dev_reply_buttons", true)

    // ---- Screen and window (21 to 25) ----
    /** 21. Screen stays on while Mevora is open. */
    val keepScreenOn = BoolPref("dev_keep_screen_on", false)
    /** 22. Hide the status bar and navigation bar. */
    val immersive = BoolPref("dev_immersive", false)
    /** 23. Block screenshots and screen recording of Mevora, and hide it in recent apps. */
    val blockScreenshots = BoolPref("dev_block_screenshots", false)
    /** 24. Screen rotation: 0 automatic, 1 portrait only, 2 landscape only. */
    val orientation = IntPref("dev_orientation", 0)
    /** 25. Brightness inside Mevora: 0 means follow the phone, otherwise 0.05 to 1. */
    val brightness = FloatPref("dev_brightness", 0f)

    // ---- More Look (26 to 36) ----
    /** 26. How see-through the glass cards are. */
    val glassOpacity = FloatPref("dev_glass_opacity", 1f)
    /** 27. Thin bright edge around glass cards. */
    val glassBorder = BoolPref("dev_glass_border", true)
    /** 28. Extra space between letters. 0 keeps the original. */
    val letterSpacing = FloatPref("dev_letter_spacing", 0f)
    /** 29. Light mode background: 0 white, 1 warm, 2 cool. */
    val lightTone = IntPref("dev_light_tone", 0)
    /** 30. Roundness of your message bubble, in dp. */
    val bubbleRadius = IntPref("dev_bubble_radius", 22)
    /** 31. Your bubble as a blend of two colours (off gives one flat colour). */
    val bubbleGradient = BoolPref("dev_bubble_gradient", true)
    /** 32. The orb takes the accent colour. */
    val orbAccent = BoolPref("dev_orb_accent", false)
    /** 33. Size of the text inside code boxes. */
    val codeTextScale = FloatPref("dev_code_text_scale", 1f)
    /** 34. Font of chat messages only: 0 same as app, 1 serif, 2 monospace, 3 cursive. */
    val chatFont = IntPref("dev_chat_font", 0)
    /** 35. Gap between paragraphs and code boxes inside a reply, in dp. */
    val paragraphGap = IntPref("dev_paragraph_gap", 8)
    /** 36. Replies with straight edges on both sides. */
    val justifyReplies = BoolPref("dev_justify_replies", false)

    // ---- More Motion (37 to 40) ----
    /** 37. Speed of the fade between screens: 0 none, 1 fast, 2 normal, 3 slow. */
    val transition = IntPref("dev_transition", 2)
    /** 38. Speed of the rise-in animation: 0 slow, 1 normal, 2 fast. */
    val appearSpeed = IntPref("dev_appear_speed", 1)
    /** 39. How far things travel when they appear, in dp. */
    val appearDistance = FloatPref("dev_appear_distance", 28f)
    /** 40. How much a button shrinks when pressed (lower is more). */
    val bounceScale = FloatPref("dev_bounce_scale", 0.93f)

    // ---- More Chat (41 to 45) ----
    /** 41. Mark shown while an answer is being written: 0 bar, 1 dot, 2 underscore, 3 none. */
    val streamCursor = IntPref("dev_stream_cursor", 0)
    /** 42. The small orb beside each reply. */
    val replyOrb = BoolPref("dev_reply_orb", true)
    /** 43. Size of that small orb. */
    val replyOrbScale = FloatPref("dev_reply_orb_scale", 1f)
    /** 44. Your messages sit on the left instead of the right. */
    val messagesLeft = BoolPref("dev_messages_left", false)
    /** 45. A small tap when a typed-out reply is finished. */
    val replyHaptic = BoolPref("dev_reply_haptic", false)

    // ---- Home and input (46 to 53) ----
    /** 46. Good morning / afternoon / evening on the empty chat screen. */
    val showGreeting = BoolPref("dev_show_greeting", true)
    /** 47. How many suggestion cards show on the empty chat screen (0 hides them). */
    val suggestionCount = IntPref("dev_suggestion_count", 4)
    /** 48. Space between chat turns, in dp. */
    val chatGap = IntPref("dev_chat_gap", 20)
    /** 49. Keyboard starts each sentence with a capital letter. */
    val autoCapitalize = BoolPref("dev_auto_capitalize", false)
    /** 50. Keyboard fixes spelling while you type. */
    val autoCorrect = BoolPref("dev_auto_correct", true)
    /** 51. Tallest the message box grows before it scrolls, in lines. */
    val inputMaxLines = IntPref("dev_input_max_lines", 6)
    /** 52. The Enter key sends (off makes Enter start a new line). */
    val enterSends = BoolPref("dev_enter_sends", true)

    // ---- More window (53 to 55) ----
    /** 53. Hide only the status bar. */
    val hideStatusBar = BoolPref("dev_hide_status_bar", false)
    /** 54. Hide only the navigation bar. */
    val hideNavBar = BoolPref("dev_hide_nav_bar", false)
    /** 55. Mevora can open over the lock screen. */
    val overLockScreen = BoolPref("dev_over_lock_screen", false)

    // ---- Settings: font and keyboard ----
    /** Mevora's own keyboard in the message box (only inside the app). */
    val customKeyboard = BoolPref("kb_custom", true)
    /** Keyboard colours: 0 glass, 1 accent, 2 solid. */
    val keyStyle = IntPref("kb_style", 0)
    /** Height of one key, in dp. */
    val keyHeight = IntPref("kb_key_height", 48)
    /** Roundness of keys, in dp. */
    val keyRadius = IntPref("kb_key_radius", 12)
    /** A small tap on every key press. */
    val keyHaptic = BoolPref("kb_haptic", true)
    /** A row of digits above the letters. */
    val keyNumberRow = BoolPref("kb_number_row", false)
    /** The emoji key next to the comma. */
    val keyEmoji = BoolPref("kb_emoji", true)

    private val keyboardAll get() = listOf(customKeyboard, keyStyle, keyHeight, keyRadius, keyHaptic, keyNumberRow, keyEmoji)

    /** Puts the keyboard settings back to how they came. */
    fun resetKeyboard() {
        keyboardAll.forEach {
            when (it) {
                is BoolPref -> it.reset()
                is IntPref -> it.reset()
                else -> Unit
            }
        }
    }

    val fontNames = listOf("Default", "Serif", "Mono", "Cursive", "Casual", "Condensed", "Light", "Heavy")

    private val casual by lazy { androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL)) }
    private val condensed by lazy { androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL)) }
    private val light by lazy { androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)) }
    private val heavy by lazy { androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)) }

    /** The font for a font style number, or null for the phone's normal font. */
    fun fontFamilyOf(i: Int): androidx.compose.ui.text.font.FontFamily? = when (i) {
        1 -> androidx.compose.ui.text.font.FontFamily.Serif
        2 -> androidx.compose.ui.text.font.FontFamily.Monospace
        3 -> androidx.compose.ui.text.font.FontFamily.Cursive
        4 -> casual
        5 -> condensed
        6 -> light
        7 -> heavy
        else -> null
    }

    val accents = listOf(
        Accent("Original", null),
        Accent("Blue", Color(0xFF2F6BDB)),
        Accent("Pink", Color(0xFFC2398F)),
        Accent("Green", Color(0xFF1E9E5A)),
        Accent("Orange", Color(0xFFE8731A)),
        Accent("Red", Color(0xFFD63B3B)),
        Accent("Teal", Color(0xFF0E9AA7)),
        Accent("Gold", Color(0xFFC99A06))
    )

    private val all get() = listOf(
        accent, themeMode, pureBlack, corners, textScale, uiScale, fontStyle, boldText, lineSpacing,
        animations, pressBounce, breathing, orbSpeed, orbScale,
        typingSpeed, autoScroll, chatTextScale, sendHaptic, bubbleWidth, replyButtons,
        keepScreenOn, immersive, blockScreenshots, orientation, brightness,
        glassOpacity, glassBorder, letterSpacing, lightTone, bubbleRadius, bubbleGradient, orbAccent, codeTextScale, chatFont, paragraphGap, justifyReplies,
        transition, appearSpeed, appearDistance, bounceScale,
        streamCursor, replyOrb, replyOrbScale, messagesLeft, replyHaptic,
        showGreeting, suggestionCount, chatGap, autoCapitalize, autoCorrect, inputMaxLines, enterSends,
        hideStatusBar, hideNavBar, overLockScreen
    )

    private var loaded = false

    /** Reads the saved values once. Safe to call many times. */
    fun init(context: Context) {
        if (loaded) return
        val sp = context.applicationContext.getSharedPreferences("startup", Context.MODE_PRIVATE)
        store = sp
        (all + keyboardAll).forEach {
            when (it) {
                is BoolPref -> it.load(sp)
                is IntPref -> it.load(sp)
                is FloatPref -> it.load(sp)
            }
        }
        loaded = true
    }

    /** Puts all 55 customisations back to how the app came. */
    fun resetAll() {
        all.forEach {
            when (it) {
                is BoolPref -> it.reset()
                is IntPref -> it.reset()
                is FloatPref -> it.reset()
            }
        }
    }

    /** Start and end colour of your message bubbles. */
    fun bubbleColors(): Pair<Color, Color> {
        val base = accents.getOrNull(accent.value)?.base ?: return flat(AuroraBlue to AuroraViolet)
        return flat(base to lerp(base, Color.Black, 0.28f))
    }

    private fun flat(p: Pair<Color, Color>) = if (bubbleGradient.value) p else p.first to p.first

    /** Colours of the orb: the accent when chosen, else blue, violet and pink. */
    fun orbColors(): List<Color> {
        val base = accents.getOrNull(accent.value)?.base
        if (!orbAccent.value || base == null) return listOf(AuroraBlue, AuroraViolet, AuroraPink, AuroraBlue)
        return listOf(base, lerp(base, Color.White, 0.45f), lerp(base, Color.Black, 0.3f), base)
    }

    /** Chat message text: chat size and chat font on top of the app's text style. */
    fun chatStyle(s: androidx.compose.ui.text.TextStyle): androidx.compose.ui.text.TextStyle {
        val family = fontFamilyOf(chatFont.value)
        return s.copy(fontSize = s.fontSize * chatTextScale.value, fontFamily = family ?: s.fontFamily)
    }

    fun cursorMark(): String = when (streamCursor.value) { 1 -> " ●"; 2 -> " _"; 3 -> ""; else -> " ▍" }

    fun transitionMs(): Int = when (transition.value) { 0 -> 1; 1 -> 100; 3 -> 400; else -> 200 }

    fun appearStiffness(): Float = when (appearSpeed.value) {
        0 -> androidx.compose.animation.core.Spring.StiffnessVeryLow
        2 -> androidx.compose.animation.core.Spring.StiffnessMedium
        else -> androidx.compose.animation.core.Spring.StiffnessLow
    }

    /** Characters added per tick and the wait between ticks, for the typing animation. */
    fun typeStep(): Int = (when (typingSpeed.value) { 0 -> 2; 2 -> 7; 3 -> 400; else -> 3 }) * (if (com.myassistant.data.Perf.lite) 2 else 1)
    fun typeDelay(): Long = when (typingSpeed.value) { 0 -> 24L; 2 -> 8L; 3 -> 1L; else -> 14L }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Suppress("DEPRECATION")
/** Applies the screen and window customisations (21 to 25 and 53 to 55) and keeps the status bar icons readable. */
@Composable
internal fun DevWindowEffects(dark: Boolean) {
    val view = LocalView.current
    val activity = view.context.findActivity() ?: return
    val keepOn = DevPrefs.keepScreenOn.value
    val secure = DevPrefs.blockScreenshots.value
    val bright = DevPrefs.brightness.value
    val orient = DevPrefs.orientation.value
    val immersive = DevPrefs.immersive.value

    LaunchedEffect(keepOn) { view.keepScreenOn = keepOn }
    LaunchedEffect(secure) {
        if (secure) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    LaunchedEffect(bright) {
        val lp = activity.window.attributes
        lp.screenBrightness = if (bright <= 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else bright.coerceIn(0.05f, 1f)
        activity.window.attributes = lp
    }
    LaunchedEffect(orient) {
        activity.requestedOrientation = when (orient) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    val hideStatus = immersive || DevPrefs.hideStatusBar.value
    val hideNav = immersive || DevPrefs.hideNavBar.value
    LaunchedEffect(hideStatus, hideNav, dark) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideStatus) controller.hide(WindowInsetsCompat.Type.statusBars()) else controller.show(WindowInsetsCompat.Type.statusBars())
        if (hideNav) controller.hide(WindowInsetsCompat.Type.navigationBars()) else controller.show(WindowInsetsCompat.Type.navigationBars())
    }
    val overLock = DevPrefs.overLockScreen.value
    LaunchedEffect(overLock) {
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            activity.setShowWhenLocked(overLock)
        } else if (overLock) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }
}
