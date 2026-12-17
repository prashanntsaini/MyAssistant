package com.myassistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The three accent colours of the app: blue, violet, pink. */
val AuroraBlue = Color(0xFF5B8CFF)
val AuroraViolet = Color(0xFF8B5CF6)
val AuroraPink = Color(0xFFEC6CB9)

val AuroraColors = listOf(AuroraBlue, AuroraViolet, AuroraPink)

/** Diagonal blue to violet to pink. Used for the user's bubbles, the send button and the orb. */
fun auroraBrush() = Brush.linearGradient(AuroraColors, start = Offset(0f, 0f), end = Offset(600f, 600f))

/**
 * The assistant's face: a soft glowing sphere. While [active] it slowly turns and breathes,
 * so the person can see at a glance that it is working.
 */
@Composable
fun AssistantOrb(size: Dp, active: Boolean = false, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val orbMode = DevPrefs.orbSpeed.value
    val baseMs = if (active) 2600 else 9000
    val spin by transition.animateFloat(0f, if (orbMode == 0) 0f else 360f, infiniteRepeatable(tween(if (orbMode == 2) baseMs / 2 else baseMs, easing = LinearEasing)), label = "spin")
    val pulse by transition.animateFloat(1f, if (orbMode == 0) 1f else if (active) 1.12f else 1.03f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
    Box(modifier.size(size).graphicsLayer { scaleX = pulse; scaleY = pulse }) {
        Box(
            Modifier.size(size).graphicsLayer { rotationZ = spin }.clip(CircleShape)
                .background(Brush.sweepGradient(DevPrefs.orbColors()))
        )
        Canvas(Modifier.size(size)) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), center = Offset(this.size.width * 0.35f, this.size.height * 0.3f), radius = this.size.width * 0.55f)
            )
        }
    }
}
