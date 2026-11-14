package app.v2c.ime.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.v2c.ime.ui.LocalV2cKeyboard
import app.v2c.ime.ui.overlay.clamp01
import app.v2c.ime.ui.overlay.ringGlow

/** What the record button shows. */
enum class RecordLook {
    /** Purple centre dot inside a gold ring. */
    READY,

    /** The ring breathes with the voice and the dot becomes a rounded-square stop symbol. */
    RECORDING,

    /** The whole button is the gold orb filling up. */
    RECOGNIZING,

    /** The orb tops up, turns white-hot and blooms; then the record symbol returns. */
    DONE,
}

private const val MORPH_SECS = 0.15

/**
 * The keyboard's mic key. Press/release go straight to the voice session (which owns the
 * tap-to-toggle / hold-to-talk decision in TapHoldDetector); every pointer must be up before a
 * release counts, even if the finger slides off the circle.
 */
@Composable
fun RecordButton(
    look: RecordLook,
    clock: GoldClock,
    description: String,
    recognizingDescription: String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    press()
                    // A real system cancel ends the event stream, which also counts as a release.
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    release()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when (look) {
            RecordLook.RECOGNIZING, RecordLook.DONE ->
                GoldOrb(done = look == RecordLook.DONE, description = recognizingDescription, modifier = Modifier.fillMaxSize())
            RecordLook.READY, RecordLook.RECORDING ->
                RecordSymbol(recording = look == RecordLook.RECORDING, clock = clock, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun RecordSymbol(recording: Boolean, clock: GoldClock, modifier: Modifier = Modifier) {
    val fill = LocalV2cKeyboard.current.recordFill
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val halo = 14.dp.toPx()
        val ringWidth = 5.dp.toPx()
        val r = size.minDimension / 2 - halo
        if (r <= 0f) return@Canvas
        // Clock state is read only while recording: the idle symbol never redraws per frame.
        val now = if (recording) clock.now else 0.0
        val glow = if (recording) ringGlow(clock.level(), now).toFloat() else 0f
        val morph = if (recording && !clock.startedAt.isNaN()) {
            val k = clamp01((now - clock.startedAt) / MORPH_SECS)
            (1 - (1 - k) * (1 - k)).toFloat()
        } else {
            0f
        }

        if (glow > 0f) {
            val outer = r + halo * glow
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFF7C52B).copy(alpha = 0.55f * glow),
                    (r / outer) to Color(0xFFF7C52B).copy(alpha = 0.55f * glow),
                    1f to Color(0x00F7C52B),
                    center = c,
                    radius = outer,
                ),
                radius = outer,
                center = c,
            )
        }
        drawCircle(fill, radius = r, center = c)
        val gold = Brush.linearGradient(*GoldColorStops, start = Offset(c.x, c.y - r), end = Offset(c.x, c.y + r))
        drawCircle(gold, radius = r - ringWidth / 2, center = c, style = Stroke(ringWidth * (1f + 0.35f * glow)))

        // Centre: a dot that morphs into a rounded-square stop symbol while recording.
        val half = r * (0.42f + (0.30f - 0.42f) * morph)
        val corner = half * (1f + (0.3f - 1f) * morph)
        drawRoundRect(
            RecordPurple,
            topLeft = Offset(c.x - half, c.y - half),
            size = Size(half * 2, half * 2),
            cornerRadius = CornerRadius(corner),
        )
    }
}
