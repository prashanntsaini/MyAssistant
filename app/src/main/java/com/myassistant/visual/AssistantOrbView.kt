package com.myassistant.visual

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The round, colourful, living orb. Soft coloured blobs drift inside a glass ball, a halo
 * glows around it, and the whole thing swells with your voice. Used on the assistant card and as the
 * floating button, so both look the same.
 *
 * With [visual] = null (or an idle assistant) it just breathes gently. Everything it draws with is created
 * once, so a frame allocates nothing.
 */
class AssistantOrbView(context: Context, private val visual: AssistantVisual?) : View(context) {

    private val cyan = Color.rgb(0, 214, 255)
    private val blue = Color.rgb(46, 98, 255)
    private val violet = Color.rgb(160, 70, 255)
    private val pink = Color.rgb(255, 64, 160)
    private val orange = Color.rgb(255, 150, 50)

    private val blobColors = intArrayOf(cyan, violet, pink, orange, blue)

    private val blobShaders = Array(blobColors.size) { i ->
        RadialGradient(
            0f, 0f, 1f,
            intArrayOf(withAlpha(blobColors[i], 255), withAlpha(blobColors[i], 170), withAlpha(blobColors[i], 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    private val haloShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(withAlpha(violet, 150), withAlpha(blue, 90), withAlpha(cyan, 0)),
        floatArrayOf(0.55f, 0.78f, 1f),
        Shader.TileMode.CLAMP
    )
    private val shineShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(190, 255, 255, 255), Color.argb(0, 255, 255, 255)),
        null,
        Shader.TileMode.CLAMP
    )

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 12, 28) }
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(170, 255, 255, 255)
    }
    private val clip = Path()

    private var level = 0f
    private var lastClipR = -1f

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val full = min(width, height) / 2f
        if (full <= 0f) return
        val t = (SystemClock.uptimeMillis() % 400_000L) / 1000f
        val st = visual?.state ?: VisualState.IDLE
        val busy = st != VisualState.IDLE && st != VisualState.ERROR
        val target = when {
            visual == null -> 0.10f + 0.05f * sin(t * 2f)
            st == VisualState.LISTENING || st == VisualState.SPEAKING ->
                if (visual.fakeLevel) 0.40f + 0.25f * sin(t * 8f) else visual.level
            st == VisualState.THINKING || st == VisualState.CONFIRMING -> 0.25f + 0.2f * sin(t * 3.4f)
            else -> 0.08f + 0.05f * sin(t * 1.6f)
        }
        level += (target - level) * 0.22f
        // Faster swirl while the assistant is busy.
        val speed = if (busy) 2.2f else 0.9f

        // Leave room around the ball for the halo.
        val r = full * (0.70f + 0.07f * level)

        // Halo.
        haloPaint.shader = haloShader
        haloPaint.alpha = (255 * (if (busy) 0.95f else 0.7f)).toInt()
        canvas.save()
        canvas.translate(cx, cy)
        val hr = full * (0.98f + 0.04f * level)
        canvas.scale(hr, hr)
        canvas.drawCircle(0f, 0f, 1f, haloPaint)
        canvas.restore()

        // The glass ball: dark base, then coloured blobs that drift and blend (screen).
        if (lastClipR != r) {
            lastClipR = r
            clip.reset()
            clip.addCircle(cx, cy, r, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawCircle(cx, cy, r, basePaint)
        for (i in blobColors.indices) {
            val a = t * speed * (0.8f + 0.23f * i) + i * 1.26f
            val ox = cos(a) * r * 0.42f
            val oy = sin(a * 1.17f + i) * r * 0.42f
            val br = r * (0.85f + 0.25f * level + 0.08f * sin(t * 2f + i))
            blobPaint.shader = blobShaders[i]
            blobPaint.alpha = (200 + 55 * level).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(cx + ox, cy + oy)
            canvas.scale(br, br)
            canvas.drawCircle(0f, 0f, 1f, blobPaint)
            canvas.restore()
        }
        // Light spot on the upper left, like glass.
        shinePaint.shader = shineShader
        canvas.save()
        canvas.translate(cx - r * 0.35f, cy - r * 0.45f)
        canvas.scale(r * 0.55f, r * 0.38f)
        canvas.drawCircle(0f, 0f, 1f, shinePaint)
        canvas.restore()
        canvas.restore()

        rimPaint.strokeWidth = r * 0.05f
        canvas.drawCircle(cx, cy, r, rimPaint)

        postInvalidateOnAnimation()
    }
}
