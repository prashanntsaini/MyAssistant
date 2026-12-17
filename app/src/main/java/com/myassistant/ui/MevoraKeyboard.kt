package com.myassistant.ui

import android.content.ClipboardManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Mevora keyboard: a keyboard drawn by the app itself. It only exists inside Mevora, so every other app keeps
 * the phone's normal keyboard. Pages: letters, symbols, more symbols, emoji.
 * It edits the end of the text (typing and delete work at the end, like a chat box).
 */

private class KbColors(val panel: Color, val key: Color, val special: Color, val text: Color, val hint: Color)

@Composable
private fun kbColors(): KbColors {
    val c = MaterialTheme.colorScheme
    return when (DevPrefs.keyStyle.value) {
        1 -> KbColors(
            lerp(c.surface, c.primary, 0.12f), lerp(c.surface, c.primary, 0.25f), lerp(c.surface, c.primary, 0.42f),
            c.onSurface, c.onSurfaceVariant
        )
        2 -> KbColors(c.surfaceContainerLowest, c.surfaceContainerHighest, c.surfaceContainerHigh, c.onSurface, c.onSurfaceVariant)
        else -> KbColors(c.surfaceContainerLow, c.onSurface.copy(alpha = 0.10f), c.onSurface.copy(alpha = 0.19f), c.onSurface, c.onSurfaceVariant)
    }
}

/** Removes the last letter, or the last emoji as a whole. */
fun backspaceOf(s: String): String {
    if (s.isEmpty()) return s
    var cut = 1
    var i = s.length
    // A variation selector (the invisible mark after some emoji) goes together with its emoji.
    if (s[i - 1] == '\uFE0F' && i >= 2) { cut++; i-- }
    if (i >= 2 && Character.isLowSurrogate(s[i - 1]) && Character.isHighSurrogate(s[i - 2])) cut++
    return s.dropLast(cut)
}

@Composable
private fun KbKey(
    label: String,
    modifier: Modifier,
    height: Dp,
    bg: Color,
    fg: Color,
    fontSize: Int = 20,
    brush: Brush? = null,
    highlighted: Boolean = false,
    repeat: Boolean = false,
    onKey: () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, label = "key")
    val shape = RoundedCornerShape(DevPrefs.keyRadius.value.dp)
    val current by rememberUpdatedState(onKey)
    val fill = if (pressed) lerp(bg, fg, 0.30f) else bg
    Box(
        modifier
            .height(height)
            .scale(scale)
            .clip(shape)
            .then(if (brush != null) Modifier.background(brush, shape) else Modifier.background(fill, shape))
            .then(if (highlighted) Modifier.border(1.5.dp, fg.copy(alpha = 0.85f), shape) else Modifier)
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    pressed = true
                    if (DevPrefs.keyHaptic.value) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    var repeated = false
                    val job = if (repeat) scope.launch {
                        delay(380)
                        while (true) { repeated = true; current(); delay(45) }
                    } else null
                    val released = tryAwaitRelease()
                    job?.cancel()
                    pressed = false
                    if (released && !repeated) current()
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = fg, fontSize = fontSize.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 1,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = fontSize.sp)
        )
    }
}

@Composable
private fun KbChip(label: String, colors: KbColors, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(colors.key).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = colors.text, style = MaterialTheme.typography.labelLarge) }
}

private val emojis = listOf(
    "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
    "🤔", "😴", "😭", "😡", "👍", "👎", "🙏", "👏",
    "💪", "🙌", "👋", "🤝", "❤️", "🔥", "✨", "🎉",
    "🎂", "🍕", "☕", "🌹", "🌙", "⭐", "☀️", "🌈",
    "🚀", "📱", "💡", "📚", "✅", "❌", "⚠️", "💯",
    "😅", "🥰", "🤗", "😇", "🙄", "😬", "🤩", "🥳"
)

@Composable
fun MevoraKeyboard(
    text: String,
    onInsert: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null
) {
    val colors = kbColors()
    val context = LocalContext.current
    val h = DevPrefs.keyHeight.value.dp
    val gap = 5.dp
    // 0 letters, 1 symbols, 2 more symbols, 3 emoji
    var page by remember { mutableIntStateOf(0) }
    // 0 off, 1 next letter only, 2 caps lock
    var shift by remember { mutableIntStateOf(0) }
    var lastShiftTap by remember { mutableLongStateOf(0L) }
    val autoCap = DevPrefs.autoCapitalize.value
    val actionBrush = DevPrefs.bubbleColors().let { Brush.linearGradient(listOf(it.first, it.second)) }

    LaunchedEffect(text, autoCap) {
        if (autoCap && shift == 0 &&
            (text.isEmpty() || text.endsWith(". ") || text.endsWith("? ") || text.endsWith("! ") || text.endsWith("\n"))
        ) shift = 1
    }

    fun typeLetter(c: String) {
        onInsert(if (shift > 0) c.uppercase() else c)
        if (shift == 1) shift = 0
    }

    @Composable
    fun androidx.compose.foundation.layout.RowScope.KChar(c: String, size: Int = 20, weight: Float = 1f, letter: Boolean = false, height: Dp = h) {
        KbKey(
            if (letter && shift > 0) c.uppercase() else c, Modifier.weight(weight), height, colors.key, colors.text, size,
            onKey = { if (letter) typeLetter(c) else onInsert(c) }
        )
    }

    @Composable
    fun androidx.compose.foundation.layout.RowScope.Back(weight: Float = 1.5f) {
        KbKey("⌫", Modifier.weight(weight), h, colors.special, colors.text, 20, repeat = true, onKey = onBackspace)
    }

    @Composable
    fun androidx.compose.foundation.layout.RowScope.EnterKey(weight: Float = 1.5f) {
        KbKey(if (DevPrefs.enterSends.value) "➤" else "↵", Modifier.weight(weight), h, colors.special, Color.White, 20, brush = actionBrush, onKey = onEnter)
    }

    @Composable
    fun androidx.compose.foundation.layout.RowScope.SpaceKey(weight: Float = 4f) {
        KbKey("Mevora", Modifier.weight(weight), h, colors.key, colors.hint, 13, onKey = { onInsert(" ") })
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(colors.panel)
            .border(0.8.dp, colors.hint.copy(alpha = 0.18f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Top strip: hide, paste, clear
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onClose != null) KbChip("⌄  Hide", colors, onClose)
            KbChip("Paste", colors) {
                val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (pasted.isNotEmpty()) onInsert(pasted)
            }
            KbChip("Clear", colors, onClear)
            Spacer(Modifier.weight(1f))
            Text("Mevora keyboard", color = colors.hint, style = MaterialTheme.typography.labelSmall)
        }

        when (page) {
            0 -> {
                if (DevPrefs.keyNumberRow.value) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        "1234567890".forEach { KChar(it.toString(), 17, height = h * 0.8f) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    "qwertyuiop".forEach { KChar(it.toString(), letter = true) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Spacer(Modifier.weight(0.5f))
                    "asdfghjkl".forEach { KChar(it.toString(), letter = true) }
                    Spacer(Modifier.weight(0.5f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey(
                        if (shift == 2) "⇪" else "⇧", Modifier.weight(1.5f), h, colors.special, colors.text, 20, highlighted = shift > 0,
                        onKey = {
                            val now = System.currentTimeMillis()
                            shift = if (now - lastShiftTap < 400) 2 else if (shift == 0) 1 else 0
                            lastShiftTap = now
                        }
                    )
                    "zxcvbnm".forEach { KChar(it.toString(), letter = true) }
                    Back()
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("?123", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 1 })
                    KChar(",")
                    if (DevPrefs.keyEmoji.value) KbKey("☺", Modifier.weight(1f), h, colors.key, colors.text, 20, onKey = { page = 3 })
                    SpaceKey(if (DevPrefs.keyEmoji.value) 3.5f else 4.5f)
                    KChar(".")
                    EnterKey()
                }
            }
            1 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) { "1234567890".forEach { KChar(it.toString()) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) { "@#₹_&-+()/".forEach { KChar(it.toString()) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("=\\<", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 2 })
                    "*\"':;!?".forEach { KChar(it.toString()) }
                    Back()
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("ABC", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 0 })
                    KChar(",")
                    SpaceKey(4.5f)
                    KChar(".")
                    EnterKey()
                }
            }
            2 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) { "~`|•√π÷×¶∆".forEach { KChar(it.toString()) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) { "£€¥$¢^°={}".forEach { KChar(it.toString()) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("?123", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 1 })
                    "\\%©®™[]".forEach { KChar(it.toString()) }
                    Back()
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("ABC", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 0 })
                    KChar(",")
                    SpaceKey(4.5f)
                    KChar(".")
                    EnterKey()
                }
            }
            else -> {
                Column(
                    Modifier.fillMaxWidth().height((h + gap) * 3 - gap).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    emojis.chunked(8).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            rowItems.forEach { KChar(it, 22) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    KbKey("ABC", Modifier.weight(1.5f), h, colors.special, colors.text, 15, onKey = { page = 0 })
                    SpaceKey(4.5f)
                    Back()
                    EnterKey()
                }
            }
        }
    }
}
