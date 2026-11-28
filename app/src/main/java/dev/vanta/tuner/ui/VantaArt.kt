package dev.vanta.tuner.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import dev.vanta.tuner.VantaViewModel

/**
 * Original VANTA artwork. Everything here is drawn from primitives in the
 * instrument-panel language of the app: hairline frames, calibration ticks,
 * a stylised V and a damped signal trace. No bitmaps, no stock art.
 */

@Composable
fun VantaMark(
    modifier: Modifier = Modifier,
    tint: Color = LocalV.current.fg
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val pad = w * 0.07f
        val frame = (w * 0.012f).coerceAtLeast(1f)

        // Outer calibration frame with a broken top edge.
        drawRect(
            color = tint.copy(alpha = 0.38f),
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(frame)
        )
        drawRect(
            color = tint,
            topLeft = Offset(pad, pad),
            size = Size(w * 0.16f, frame * 2f)
        )
        drawRect(
            color = tint,
            topLeft = Offset(w - pad - w * 0.16f, pad),
            size = Size(w * 0.16f, frame * 2f)
        )

        // The V is built from two tapered strokes and a solid vertex block.
        val left = Path().apply {
            moveTo(w * 0.245f, h * 0.285f)
            lineTo(w * 0.395f, h * 0.285f)
            lineTo(w * 0.500f, h * 0.575f)
            lineTo(w * 0.500f, h * 0.700f)
            close()
        }
        val right = Path().apply {
            moveTo(w * 0.755f, h * 0.285f)
            lineTo(w * 0.605f, h * 0.285f)
            lineTo(w * 0.500f, h * 0.575f)
            lineTo(w * 0.500f, h * 0.700f)
            close()
        }
        drawPath(left, tint)
        drawPath(right, tint)

        // Vertex node and a baseline rail.
        drawRect(tint, topLeft = Offset(w * 0.455f, h * 0.660f), size = Size(w * 0.09f, h * 0.09f))
        drawRect(
            tint.copy(alpha = 0.55f),
            topLeft = Offset(w * 0.245f, h * 0.820f),
            size = Size(w * 0.510f, frame)
        )

        // Small scale ticks, four on each side.
        repeat(4) { i ->
            val x = w * (0.245f + i * 0.065f)
            drawLine(tint.copy(alpha = 0.7f), Offset(x, h * 0.865f), Offset(x, h * 0.895f), frame)
            val xr = w * (0.755f - i * 0.065f)
            drawLine(tint.copy(alpha = 0.7f), Offset(xr, h * 0.865f), Offset(xr, h * 0.895f), frame)
        }
    }
}

@Composable
fun SignalTrace(
    modifier: Modifier = Modifier,
    phase: Float = 0f,
    animate: Boolean = true,
    tint: Color = LocalV.current.fg
) {
    val transition = rememberInfiniteTransition()
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    // The screen-shot host freezes motion so generated PNGs stay byte-stable.
    val livePhase = if (animate && !VantaViewModel.previewMode) phase + drift else phase
    val pulse = if (animate && !VantaViewModel.previewMode) 0.92f + 0.16f * drift else 1f
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val mid = h * 0.52f

        repeat(5) { i ->
            val y = h * i / 4f
            drawLine(tint.copy(alpha = 0.10f), Offset(0f, y), Offset(w, y), 1f)
        }
        repeat(9) { i ->
            val x = w * i / 8f
            drawLine(tint.copy(alpha = 0.07f), Offset(x, 0f), Offset(x, h), 1f)
        }

        val path = Path()
        val steps = 180
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = t * w
            val envelope = exp(-2.4f * t)
            val wave = sin((t * 7.2f + livePhase) * 2f * PI.toFloat()) * envelope
            val notch = if (t in 0.16f..0.19f) -0.85f else 0f
            val y = mid - (wave * 0.34f * pulse + notch * 0.42f) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            tint,
            style = Stroke(width = (h * 0.030f).coerceAtLeast(1f), cap = StrokeCap.Square)
        )
        drawLine(tint.copy(alpha = 0.30f), Offset(0f, mid), Offset(w, mid), 1f)
        drawRect(tint, topLeft = Offset(w * 0.16f, mid - h * 0.42f), size = Size(1.5f, h * 0.84f))
    }
}

@Composable
fun DialPlate(
    value: Float,
    modifier: Modifier = Modifier,
    tint: Color = LocalV.current.fg
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val r = minOf(w, h) * 0.40f
        val cx = w * 0.5f
        val cy = h * 0.5f
        val start = 135f
        val sweep = 270f
        val v = value.coerceIn(0f, 1f)

        repeat(41) { i ->
            val a = (start + sweep * i / 40f) * PI.toFloat() / 180f
            val major = i % 5 == 0
            val outer = Offset(cx + cos(a) * r, cy + sin(a) * r)
            val inner = Offset(cx + cos(a) * (r * if (major) 0.80f else 0.89f), cy + sin(a) * (r * if (major) 0.80f else 0.89f))
            drawLine(
                color = if (major) tint else tint.copy(alpha = 0.42f),
                start = inner,
                end = outer,
                strokeWidth = if (major) 2f else 1f
            )
        }

        drawArc(
            color = tint.copy(alpha = 0.16f),
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = 3f)
        )
        drawArc(
            color = tint,
            startAngle = start,
            sweepAngle = sweep * v,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = 3f, cap = StrokeCap.Square)
        )

        val needle = (start + sweep * v) * PI.toFloat() / 180f
        drawLine(
            color = tint,
            start = Offset(cx, cy),
            end = Offset(cx + cos(needle) * r * 0.70f, cy + sin(needle) * r * 0.70f),
            strokeWidth = 2.4f,
            cap = StrokeCap.Round
        )
        drawCircle(tint, radius = r * 0.07f, center = Offset(cx, cy))
        drawCircle(tint.copy(alpha = 0.55f), radius = r * 0.13f, center = Offset(cx, cy), style = Stroke(1f))
    }
}

@Composable
fun WaveGlyph(
    seed: Int = 0,
    modifier: Modifier = Modifier,
    tint: Color = LocalV.current.fg
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val bars = 11
        val slot = w / bars
        val barW = slot * 0.46f
        repeat(bars) { i ->
            val raw = ((seed * 31 + i * 17) % 9 + 9) % 9
            val frac = 0.18f + raw / 9f * 0.70f
            val bh = h * frac
            val x = i * slot + (slot - barW) * 0.5f
            drawRect(
                color = if (i % 3 == 0) tint else tint.copy(alpha = 0.48f),
                topLeft = Offset(x, h - bh),
                size = Size(barW, bh)
            )
        }
        drawLine(tint.copy(alpha = 0.32f), Offset(0f, h - 1f), Offset(w, h - 1f), 1f)
    }
}

@Composable
fun CalibrationStrip(
    modifier: Modifier = Modifier,
    tint: Color = LocalV.current.fg
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val count = 36
        repeat(count) { i ->
            val x = w * i / (count - 1f)
            val major = i % 6 == 0
            val top = if (major) h * 0.20f else h * 0.48f
            drawLine(
                color = if (major) tint else tint.copy(alpha = 0.45f),
                start = Offset(x, top),
                end = Offset(x, h),
                strokeWidth = if (major) 1.6f else 1f
            )
        }
        drawLine(tint.copy(alpha = 0.5f), Offset(0f, h), Offset(w, h), 1f)
        drawRect(tint, topLeft = Offset(w * 0.64f, h * 0.10f), size = Size(w * 0.02f, h * 0.42f))
    }
}
