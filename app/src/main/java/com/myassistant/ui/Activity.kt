package com.myassistant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** The four stages of a researched answer, in order. */
private val STAGES = listOf("Thinking", "Searching", "Learning", "Answering")

private fun stageOf(activity: String): Int = when {
    activity.contains("Search", ignoreCase = true) || activity.contains("YouTube", ignoreCase = true) -> 1
    activity.contains("learning", ignoreCase = true) || activity.contains("Reading", ignoreCase = true) -> 2
    activity.contains("Writing", ignoreCase = true) -> 3
    else -> 0
}

/**
 * Shows what the assistant is doing while it works: a changing line of text, a sweeping light bar
 * and four stage markers (Thinking, Searching, Learning, Answering) where the current one glows.
 * Phone actions ("Opening app…") show the line and the bar only, without the stages.
 */
@Composable
fun ActivityIndicator(activity: String, fallback: String, modifier: Modifier = Modifier) {
    val line = activity.ifEmpty { fallback }
    val stage = stageOf(line)
    val research = line.contains("Think", true) || line.contains("Search the", true) || line.contains("Searching the", true) ||
        line.contains("learning", true) || line.contains("Writing", true)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WaveDots()
            AnimatedContent(
                targetState = line,
                transitionSpec = {
                    (slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220))) togetherWith
                        (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
                },
                label = "activityLine"
            ) { text ->
                Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SweepBar()
        if (research) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                STAGES.forEachIndexed { i, name ->
                    val alpha by animateFloatAsState(if (i <= stage) 1f else 0.3f, tween(300), label = "stage$i")
                    Text(
                        (if (i < stage) "✓ " else "") + name,
                        modifier = Modifier.graphicsLayer { this.alpha = alpha },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (i == stage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Three dots that rise and fall one after another. */
@Composable
private fun WaveDots() {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(width = 30.dp, height = 18.dp)) {
        repeat(3) { i ->
            val lift = sin((phase + i * 0.18f) * 2 * PI.toFloat())
            drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(size.width * (0.17f + i * 0.33f), size.height / 2 - lift * 4.dp.toPx()))
        }
    }
}

/** A thin bar with a soft light that keeps moving, so the screen never looks frozen. */
@Composable
private fun SweepBar() {
    val transition = rememberInfiniteTransition(label = "sweep")
    val x by transition.animateFloat(-0.4f, 1.2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "x")
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val glow = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
        drawRoundRect(base, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
        val w = size.width * 0.4f
        val start = size.width * x
        drawRoundRect(
            Brush.horizontalGradient(listOf(glow.copy(alpha = 0f), glow, glow.copy(alpha = 0f)), startX = start, endX = start + w),
            topLeft = Offset(0f, 0f), size = Size(size.width, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height)
        )
    }
}
