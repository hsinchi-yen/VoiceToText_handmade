package app.v2c.ime.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.v2c.ime.ui.overlay.OrbLook
import app.v2c.ime.ui.overlay.ProgressEstimator
import app.v2c.ime.ui.overlay.ProgressPhase
import app.v2c.ime.ui.overlay.easeToFull
import app.v2c.ime.ui.overlay.orbLook
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private data class OrbFrame(val look: OrbLook, val t: Double)

/**
 * Gold liquid progress orb (port of the desktop overlay's Orb.svelte): the liquid rises while
 * recognizing, a soft core light breathes behind it, and once [done] the ball tops up to 100%,
 * turns white-hot and blooms outward. There is no real progress signal, so the fill is an
 * estimate that never goes back. Runs its own frame loop only while it is shown.
 */
@Composable
fun GoldOrb(done: Boolean, description: String, modifier: Modifier = Modifier) {
    val isDone by rememberUpdatedState(done)
    var frame by remember { mutableStateOf(OrbFrame(orbLook(0.0, 0.0), 0.0)) }
    LaunchedEffect(Unit) {
        val est = ProgressEstimator()
        var doneAt: Double? = null
        // Fill reached before done, so the top-up eases from there instead of jumping.
        var lastBeforeDone = 0.0
        while (true) {
            withFrameNanos { ns ->
                val t = ns / 1e9
                if (isDone) {
                    if (doneAt == null) doneAt = t
                    est.setPhase(ProgressPhase.DONE, t)
                } else {
                    doneAt = null
                    est.setPhase(ProgressPhase.RECOGNIZING, t)
                }
                val doneSecs = doneAt?.let { t - it }
                val p = if (doneSecs == null) {
                    est.value(t).also { lastBeforeDone = it }
                } else {
                    easeToFull(lastBeforeDone, doneSecs)
                }
                frame = OrbFrame(orbLook(p, t, doneSecs), t)
            }
        }
    }
    Canvas(
        modifier.semantics {
            contentDescription = description
            // The fill is only an estimate: announce an indeterminate progress bar.
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
    ) {
        val f = frame
        val look = f.look
        val t = f.t
        val glow = 14.dp.toPx()
        val c = Offset(size.width / 2, size.height / 2)
        // The ball leaves room around it for the bloom.
        val r = size.minDimension / 2 - glow
        if (r <= 0f) return@Canvas

        if (look.bloom > 0) {
            val outer = r + glow * look.bloom.toFloat()
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFFFD65A).copy(alpha = (0.85 * look.bloom).toFloat()),
                    (r / outer) to Color(0xFFFFD65A).copy(alpha = (0.85 * look.bloom).toFloat()),
                    1f to Color(0x00FFD65A),
                    center = c,
                    radius = outer,
                ),
                radius = outer,
                center = c,
            )
        }

        val ball = Path().apply { addOval(Rect(c, r)) }
        clipPath(ball) {
            drawRect(Color(0x14F7C52B))
            // Core light behind the liquid (breathes until done).
            val cr = max(0.5f, r * look.core.toFloat())
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xD9FFFBE8),
                    0.45f to Color(0x80FFE680),
                    1f to Color(0x00E07A1F),
                    center = c,
                    radius = cr,
                ),
                radius = cr,
                center = c,
            )
            // Liquid: two layers, the front one with a small wave sliding right like the trace.
            val top = c.y - r
            val level = c.y + r - look.fill.toFloat() * 2 * r
            val a = look.wave * r
            val liquid = Brush.verticalGradient(*GoldColorStops, startY = top, endY = c.y + r)
            val step = 1.dp.toPx()
            for ((shift, alpha) in listOf(2.2 to 0.4f, 0.0 to 1f)) {
                val surface = Path().apply {
                    moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width) {
                        val y = level + a * sin((x / size.width) * 2 * PI * 1.1 - t * 7 + shift)
                        lineTo(x, y.toFloat())
                        x += step
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(surface, liquid, alpha = alpha)
            }
            // Finish: the whole ball turns white-hot.
            if (look.hot > 0) drawRect(Color(0xFFFFF8DC).copy(alpha = (0.7 * look.hot).toFloat()))
        }
        drawCircle(Color(0xA6F7C52B), radius = r, center = c, style = Stroke(1.5.dp.toPx()))
    }
}
