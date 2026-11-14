package app.v2c.ime.ui.overlay

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Pure helpers for the keyboard's recording / recognizing animation, ported from the desktop
 * overlay (apps/desktop/ui/overlay/wave.js) so the phone and Windows look the same: level
 * history + ECG trace shape, the estimated progress, and the gold progress orb's look.
 * No Android or Compose types here so everything is unit-testable. Times are in seconds.
 *
 * Like the desktop, the animation ignores the system "remove animations" setting: a frozen
 * trace no longer reads as "listening" (user decision 2026-11-14).
 */

/** Samples older than this (seconds) are dropped from the history. */
const val HISTORY_SECS = 3.0

/** The trace shows this many seconds of signal across its width (must stay below HISTORY_SECS). */
const val WINDOW_SECS = 2.0

/** Rendering lags the newest sample by this much so there is always a next sample to lerp to. */
const val RENDER_DELAY_SECS = 0.06

internal fun clamp01(v: Double): Double = if (v.isFinite()) min(1.0, max(0.0, v)) else 0.0

// ---- Colours ----------------------------------------------------------------------------------

/** Golden gradient for the trace and the orb: light gold -> gold -> amber (ARGB). */
val GOLD_STOPS: List<Pair<Float, Long>> = listOf(
    0f to 0xFFFFE680,
    0.35f to 0xFFF7C52B,
    0.7f to 0xFFEE9B1F,
    1f to 0xFFE07A1F,
)

/** Recording dots (trace head, record button centre) use v2c's purple. */
const val RECORD_PURPLE: Long = 0xFF9B7BFF

/** Time-stamped level history (a ring buffer by age). */
class LevelHistory(private val maxAgeSecs: Double = HISTORY_SECS) {
    private val t = ArrayDeque<Double>()
    private val v = ArrayDeque<Double>()

    val times: List<Double> get() = t.toList()
    val values: List<Double> get() = v.toList()
    val size: Int get() = t.size

    fun push(level: Double, now: Double) {
        t.addLast(now)
        v.addLast(clamp01(level))
        while (t.size > 2 && now - t.first() > maxAgeSecs) {
            t.removeFirst()
            v.removeFirst()
        }
    }

    fun clear() {
        t.clear()
        v.clear()
    }

    /** Linearly interpolated level at time [at]; 0 before the first sample, last value after. */
    fun sampleAt(at: Double): Double {
        val n = t.size
        if (n == 0) return 0.0
        if (at <= t[0]) return if (at < t[0]) 0.0 else v[0]
        if (at >= t[n - 1]) return v[n - 1]
        var i = n - 1
        while (i > 0 && t[i - 1] > at) i--
        val t0 = t[i - 1]
        val t1 = t[i]
        val k = if (t1 > t0) (at - t0) / (t1 - t0) else 1.0
        return v[i - 1] + (v[i] - v[i - 1]) * k
    }
}

/** Gaussian bump centred at [c] with width [w]. */
private fun bump(x: Double, c: Double, w: Double): Double {
    val d = (x - c) / w
    return exp(-(d * d))
}

/**
 * Heartbeat/sine mix at time [t]: a PQRST-like beat every 0.5 s plus two slow sines so the line
 * is never a stiff repeat. Result is within [-1, 1].
 */
fun ecgShape(t: Double): Double {
    val period = 0.5
    val ph = ((t % period) + period) % period
    val beat = 0.12 * bump(ph, 0.1, 0.035) - // P
        0.25 * bump(ph, 0.185, 0.015) + // Q
        1.0 * bump(ph, 0.215, 0.02) - // R (spike)
        0.4 * bump(ph, 0.25, 0.02) + // S
        0.22 * bump(ph, 0.36, 0.05) // T
    val sines = 0.3 * sin(2 * PI * 5 * t) + 0.2 * sin(2 * PI * 11 * t + 1.3)
    return max(-1.0, min(1.0, 0.9 * beat + 0.3 * sines))
}

/** Amplitude (0..1 of the half height) for a level: a gentle idle wiggle at silence. */
fun amplitude(level: Double): Double = 0.06 + 0.94 * clamp01(level).pow(0.7)

/**
 * The trace as [count] y values in -1..1 (index 0 = now = left, last = oldest = right). Each
 * point reads the level at its own time, so new signal enters on the left and the trace travels
 * right like a marquee. Sampled on an absolute time grid: every frame draws the same points of
 * the shape, moved right by [traceOffset], so narrow spikes keep their height (no shimmer).
 */
fun buildTrace(history: LevelHistory, now: Double, count: Int): DoubleArray {
    val out = DoubleArray(count)
    val step = WINDOW_SECS / (count - 1)
    val base = floor(now / step) * step
    for (i in 0 until count) {
        val t = base - i * step
        out[i] = amplitude(history.sampleAt(t - RENDER_DELAY_SECS)) * ecgShape(t)
    }
    return out
}

/** How far (in points, 0..1) the grid-sampled trace has moved right since its newest grid point. */
fun traceOffset(now: Double, count: Int): Double {
    val step = WINDOW_SECS / (count - 1)
    return now / step - floor(now / step)
}

// ---- Estimated progress -----------------------------------------------------------------------

const val TRANSCRIBE_TARGET = 0.6
const val TRANSCRIBE_TAU = 0.8
const val POLISH_TARGET = 0.92
const val POLISH_TAU = 1.2

/**
 * Android has no separate polish phase: recognizing (including zh-TW conversion or translation)
 * eases straight towards the desktop's final target.
 */
const val RECOGNIZE_TARGET = POLISH_TARGET
const val RECOGNIZE_TAU = 1.5

enum class ProgressPhase { IDLE, TRANSCRIBING, POLISHING, RECOGNIZING, DONE }

/**
 * Progress has no real signal: it eases asymptotically towards a per-phase target and never goes
 * backwards. DONE snaps to 1; anything that is not a processing phase resets.
 */
class ProgressEstimator {
    var phase: ProgressPhase = ProgressPhase.IDLE
        private set
    private var since = 0.0
    private var from = 0.0

    private val ProgressPhase.processing: Boolean
        get() = this == ProgressPhase.TRANSCRIBING || this == ProgressPhase.POLISHING ||
            this == ProgressPhase.RECOGNIZING

    /** Call when the phase changes (or repeats); repeated same phases are ignored. */
    fun setPhase(kind: ProgressPhase, now: Double) {
        if (kind == phase) return
        from = when {
            kind.processing -> if (phase.processing) value(now) else 0.0
            kind == ProgressPhase.DONE -> 1.0
            else -> 0.0
        }
        phase = kind
        since = now
    }

    fun value(now: Double): Double {
        val dt = max(0.0, now - since)
        return when (phase) {
            ProgressPhase.TRANSCRIBING -> max(from, TRANSCRIBE_TARGET * (1 - exp(-dt / TRANSCRIBE_TAU)))
            ProgressPhase.POLISHING -> max(from, easeTowards(POLISH_TARGET, POLISH_TAU, dt))
            ProgressPhase.RECOGNIZING -> max(from, easeTowards(RECOGNIZE_TARGET, RECOGNIZE_TAU, dt))
            ProgressPhase.DONE -> 1.0
            ProgressPhase.IDLE -> 0.0
        }
    }

    private fun easeTowards(target: Double, tau: Double, dt: Double): Double =
        target - (target - min(from, target)) * exp(-dt / tau)
}

// ---- Progress orb -----------------------------------------------------------------------------

/** Done: the liquid tops up from where it was to 100% over this long. */
const val DONE_FILL_SECS = 0.12

/** Done: the outward bloom peaks after BLOOM_RISE_SECS and is gone after BLOOM_SECS. */
const val BLOOM_RISE_SECS = 0.08
const val BLOOM_SECS = 0.4

/** How long the keyboard keeps the finished orb before the record symbol comes back. */
const val DONE_HOLD_SECS = 0.45

/** Fill (0..1) at [doneSecs] after done, easing out from [from] to 1. */
fun easeToFull(from: Double, doneSecs: Double): Double {
    val k = clamp01(doneSecs / DONE_FILL_SECS)
    val f = clamp01(from)
    val inv = 1 - k
    return f + (1 - f) * (1 - inv * inv * inv)
}

/**
 * Look of the orb: [fill] liquid level 0..1, [wave] surface wave amplitude as a fraction of the
 * radius, [core] radius of the breathing core light as a fraction of the radius, [hot] 0..1
 * white-hot overlay at the finish, [bloom] 0..1 strength of the outward glow at the finish.
 */
data class OrbLook(val fill: Double, val wave: Double, val core: Double, val hot: Double, val bloom: Double)

/** Look of the orb for fill [p] at time [t]; [doneSecs] is the time since done (null before). */
fun orbLook(p: Double, t: Double, doneSecs: Double? = null): OrbLook {
    val fill = clamp01(p)
    val done = doneSecs != null
    val d = if (doneSecs != null) max(0.0, doneSecs) else 0.0
    val calm = if (done) max(0.0, 1 - d / 0.15) else 1.0
    val wave = 0.12 * calm * min(1.0, fill * 8)
    val breathe = if (done) 1.0 else 1 + 0.05 * sin(t * 4.2)
    val core = if (done) 1.25 else (0.35 + 0.65 * sqrt(fill)) * breathe
    val hot = if (done) clamp01(d / 0.15) else 0.0
    val bloom = when {
        !done -> 0.0
        d < BLOOM_RISE_SECS -> d / BLOOM_RISE_SECS
        else -> max(0.0, 1 - (d - BLOOM_RISE_SECS) / (BLOOM_SECS - BLOOM_RISE_SECS))
    }
    return OrbLook(fill, wave, core, hot, bloom)
}

// ---- Steady sampling --------------------------------------------------------------------------

const val SAMPLE_SECS = 0.05
const val STALL_SECS = 0.3
private const val STALL_TAU = 0.15

/**
 * Feeds the history at a steady cadence from the animation loop, whether or not level events
 * arrive (~10 Hz here). If events stop for longer than STALL_SECS the level decays towards 0
 * instead of freezing.
 */
class LevelSampler(private val history: LevelHistory) {
    private var level = 0.0
    private var eventAt = Double.NEGATIVE_INFINITY
    private var pushedAt = Double.NEGATIVE_INFINITY

    /** A level event arrived (even if the value is unchanged). */
    fun setLevel(level: Double, now: Double) {
        this.level = clamp01(level)
        eventAt = now
    }

    fun effective(now: Double): Double {
        val stale = now - eventAt - STALL_SECS
        return if (stale > 0) level * exp(-stale / STALL_TAU) else level
    }

    /** Call every frame; pushes a sample when at least SAMPLE_SECS passed since the last one. */
    fun tick(now: Double) {
        if (now - pushedAt >= SAMPLE_SECS) {
            history.push(effective(now), now)
            pushedAt = now
        }
    }
}

/**
 * Record-button ring "breath" for the current level: 0 at silence, up to 1 when loud, plus a slow
 * idle pulse so the button reads as live even in a quiet room. Returns 0..1.
 */
fun ringGlow(level: Double, t: Double): Double {
    val idle = 0.15 + 0.1 * sin(t * 3.0)
    return clamp01(max(idle, clamp01(level).pow(0.6)))
}
