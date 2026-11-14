package app.v2c.ime.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import app.v2c.ime.ui.overlay.LevelHistory
import app.v2c.ime.ui.overlay.LevelSampler
import app.v2c.ime.ui.overlay.buildTrace

/**
 * Frame clock + level history shared by the gold trace and the record button's breathing ring
 * while recording. [now] is Compose state read only in draw lambdas, so each frame redraws
 * without recomposing. The history is plain data mutated on the main thread by the frame loop.
 * Android glue around the pure [LevelHistory] / [LevelSampler]; not unit tested.
 */
@Stable
class GoldClock {
    /** Frame time in seconds (monotonic). */
    var now by mutableDoubleStateOf(0.0)
        private set

    /** Frame time of the first frame after [restart]; NaN until then. */
    var startedAt = Double.NaN
        private set

    private var history = LevelHistory()
    private var sampler = LevelSampler(history)
    private var seenEvents = Int.MIN_VALUE

    /** A new recording: drop the old signal so the trace starts flat. */
    fun restart() {
        history = LevelHistory()
        sampler = LevelSampler(history)
        seenEvents = Int.MIN_VALUE
        startedAt = Double.NaN
    }

    fun onFrame(t: Double, level: Float, events: Int) {
        if (startedAt.isNaN()) startedAt = t
        if (events != seenEvents) {
            seenEvents = events
            sampler.setLevel(level.toDouble(), t)
        }
        sampler.tick(t)
        now = t
    }

    fun trace(count: Int): DoubleArray = buildTrace(history, now, count)

    /** The current (stall-decayed) level, 0..1. */
    fun level(): Double = sampler.effective(now)
}

/**
 * A [GoldClock] that ticks every frame while [running] and not at all otherwise (no idle
 * battery cost). [level] / [events] are read once per frame.
 */
@Composable
fun rememberGoldClock(running: Boolean, level: () -> Float, events: () -> Int): GoldClock {
    val clock = remember { GoldClock() }
    val readLevel by rememberUpdatedState(level)
    val readEvents by rememberUpdatedState(events)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        clock.restart()
        while (true) {
            withFrameNanos { ns -> clock.onFrame(ns / 1e9, readLevel(), readEvents()) }
        }
    }
    return clock
}
