package app.v2c.ime.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.v2c.ime.ui.overlay.GOLD_STOPS
import app.v2c.ime.ui.overlay.RECORD_PURPLE
import app.v2c.ime.ui.overlay.traceOffset
import kotlin.math.max

internal val GoldColorStops: Array<Pair<Float, Color>> =
    GOLD_STOPS.map { (k, c) -> k to Color(c) }.toTypedArray()

internal val RecordPurple = Color(RECORD_PURPLE)

private val Gold = Color(0xFFF7C52B)

/**
 * Golden oscilloscope/ECG trace (port of the desktop overlay's Wave.svelte): the newest signal
 * enters on the left at a purple head dot and travels right like a marquee, fading out on the
 * right. Redrawn every frame from [clock]; the clock only ticks while recording.
 */
@Composable
fun GoldTrace(clock: GoldClock, modifier: Modifier = Modifier) {
    Canvas(
        // Offscreen so the right-side fade (DstIn) masks only the trace, not the keyboard.
        modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
    ) {
        clock.now // read in the draw phase: a new frame redraws without recomposing
        val headR = 2.6.dp.toPx()
        val count = max(8, (size.width / 1.5.dp.toPx()).toInt())
        val trace = clock.trace(count)
        val off = traceOffset(clock.now, count)
        val mid = size.height / 2
        val half = size.height / 2 - 3.dp.toPx()
        // Leave room on the left for the head dot (the newest point).
        val x0 = headR * 2 + 1.dp.toPx()
        val dx = (size.width - x0) / (count - 1)
        val path = Path().apply {
            // Keep the line (and the head dot) attached to the left edge between grid points.
            moveTo(x0, (mid - trace[0] * half).toFloat())
            for (i in trace.indices) {
                lineTo((x0 + (i + off) * dx).toFloat(), (mid - trace[i] * half).toFloat())
            }
        }
        strokeTrace(path, 7.dp.toPx(), SolidColor(Gold.copy(alpha = 0.14f))) // soft glow
        strokeTrace(path, 4.dp.toPx(), SolidColor(Gold.copy(alpha = 0.3f)))
        // Core line: light gold where the voice enters, deep amber as it leaves.
        strokeTrace(path, 1.8.dp.toPx(), Brush.horizontalGradient(*GoldColorStops, startX = x0, endX = size.width))

        val head = Offset(x0, (mid - trace[0] * half).toFloat())
        drawCircle(
            Brush.radialGradient(
                listOf(RecordPurple.copy(alpha = 0.6f), RecordPurple.copy(alpha = 0f)),
                center = head,
                radius = headR * 2.6f,
            ),
            radius = headR * 2.6f,
            center = head,
        )
        drawCircle(RecordPurple, radius = headR, center = head)

        // The trail fades out as it travels off to the right.
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Black,
                0.65f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
}

private fun DrawScope.strokeTrace(path: Path, width: Float, brush: Brush) {
    drawPath(path, brush, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
