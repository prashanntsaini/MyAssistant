package com.myassistant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Rises and fades in once, with a soft spring. */
fun Modifier.popIn(enabled: Boolean, delayMillis: Int = 0, fromX: Float = 0f): Modifier = composed {
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(delayMillis.toLong())
            progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow))
        }
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 28.dp.toPx()
        translationX = (1f - progress.value) * fromX.dp.toPx()
    }
}

/** Shrinks a little while a finger is on it. */
fun Modifier.pressBounce(source: InteractionSource, enabled: Boolean): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (enabled && pressed) 0.93f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "press"
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** A slow, small pulse that invites a tap. */
fun Modifier.breathe(enabled: Boolean): Modifier = composed {
    if (!enabled) return@composed Modifier
    val transition = rememberInfiniteTransition(label = "breathe")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "scale"
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}
