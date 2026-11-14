package app.v2c.ime.ui.overlay

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max

/** Mirrors apps/desktop/ui/lib/overlay-wave.test.js so both ports behave the same. */
class GoldWaveTest {

    private fun peak(a: DoubleArray) = a.maxOf { abs(it) }

    // ---- LevelHistory -----------------------------------------------------------------------

    @Test
    fun historyInterpolatesLinearly() {
        val h = LevelHistory()
        h.push(0.0, 1.0)
        h.push(1.0, 1.05)
        assertEquals(0.5, h.sampleAt(1.025), 1e-5)
        assertEquals(0.0, h.sampleAt(1.0), 0.0)
        assertEquals(1.0, h.sampleAt(2.0), 0.0) // holds the last value
        assertEquals(0.0, h.sampleAt(0.5), 0.0) // before the first sample
    }

    @Test
    fun historyClampsLevelsAndIgnoresJunk() {
        val h = LevelHistory()
        h.push(5.0, 0.0)
        h.push(Double.NaN, 0.05)
        h.push(-1.0, 0.1)
        assertEquals(listOf(1.0, 0.0, 0.0), h.values)
    }

    @Test
    fun historyDropsOldSamples() {
        val h = LevelHistory(1.0)
        for (i in 0..40) h.push(0.5, i * 0.05)
        assertTrue(h.times[0] >= 2 - 1 - 1e-9)
        assertTrue(h.size < 25)
    }

    @Test
    fun emptyHistoryIsSafe() {
        assertEquals(0.0, LevelHistory().sampleAt(1.0), 0.0)
    }

    // ---- Trace --------------------------------------------------------------------------------

    @Test
    fun ecgShapeStaysInRangeAndHasSpikes() {
        var m = 0.0
        var t = 0.0
        while (t < 3) {
            val y = ecgShape(t)
            assertTrue(abs(y) <= 1.0)
            m = max(m, abs(y))
            t += 0.002
        }
        assertTrue(m > 0.5)
    }

    @Test
    fun amplitudeHasAnIdleFloorAndGrowsWithLevel() {
        assertTrue(amplitude(0.0) > 0)
        assertTrue(amplitude(0.0) < 0.15)
        assertEquals(1.0, amplitude(1.0), 1e-5)
        assertTrue(amplitude(0.5) > amplitude(0.2))
    }

    @Test
    fun traceIsFlatAtSilenceAndLargeWhenLoud() {
        val quiet = LevelHistory()
        val loud = LevelHistory()
        for (i in 0 until 60) {
            quiet.push(0.0, i * 0.05)
            loud.push(1.0, i * 0.05)
        }
        assertTrue(peak(buildTrace(quiet, 3.0, 100)) < 0.15)
        assertTrue(peak(buildTrace(loud, 3.0, 100)) > 0.5)
    }

    @Test
    fun indexZeroIsTheNewestSignalOnTheLeft() {
        val h = LevelHistory()
        // Silence for 2 s, then loud: only the left (newest) part of the trace is large.
        for (i in 0..50) h.push(if (i * 0.05 >= 2.0) 1.0 else 0.0, i * 0.05)
        val tr = buildTrace(h, 2.5, 100)
        assertTrue(peak(tr.copyOfRange(0, 20)) > 0.3)
        assertTrue(peak(tr.copyOfRange(40, 100)) < 0.15)
    }

    @Test
    fun marqueeShiftsTheSameShapeRight() {
        val h = LevelHistory()
        for (i in 0 until 100) h.push(1.0, i * 0.05)
        val step = WINDOW_SECS / 199
        val t0 = (floor(4 / step) + 0.5) * step // between grid points
        val a = buildTrace(h, t0, 200)
        val b = buildTrace(h, t0 + 20 * step, 200)
        var diff = 0.0
        for (i in 0 until 150) diff = max(diff, abs(b[i + 20] - a[i]))
        assertTrue(diff < 1e-6)
    }

    @Test
    fun marqueeSpikesDoNotShimmerAndOffsetTracksTime() {
        val h = LevelHistory()
        for (i in 0 until 100) h.push(1.0, i * 0.05)
        val count = 110
        val peaks = (0 until 60).map { f -> peak(buildTrace(h, 4 + f / 60.0, count)) }
        assertTrue(peaks.max() - peaks.min() < 0.02)
        val step = WINDOW_SECS / (count - 1)
        val g = floor(4 / step) * step
        assertEquals(0.25, traceOffset(g + 0.25 * step, count), 1e-6)
        assertEquals(0.75, traceOffset(g + 0.75 * step, count), 1e-6)
    }

    @Test
    fun aLoudStretchKeepsItsSizeWhileTravellingRight() {
        val h = LevelHistory()
        for (i in 0..60) {
            val t = i * 0.05
            h.push(if (t >= 1.0 && t < 1.3) 1.0 else 0.0, t)
        }
        val count = 200
        fun loudCentre(now: Double): Double {
            val loud = buildTrace(h, now, count).withIndex().filter { abs(it.value) > 0.3 }.map { it.index }
            assertTrue(loud.isNotEmpty())
            return loud.average() / (count - 1)
        }
        assertTrue(loudCentre(2.4) > loudCentre(1.6) + 0.25)
        assertTrue(peak(buildTrace(h, 2.4, count)) > 0.5)
    }

    // ---- ProgressEstimator --------------------------------------------------------------------

    @Test
    fun transcribingEasesTowardsSixtyPercent() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.TRANSCRIBING, 10.0)
        assertEquals(0.0, p.value(10.0), 0.0)
        assertEquals(TRANSCRIBE_TARGET * (1 - exp(-1.0)), p.value(10.8), 1e-5)
        assertTrue(p.value(40.0) < TRANSCRIBE_TARGET + 1e-9)
        assertTrue(p.value(11.0) > p.value(10.5))
    }

    @Test
    fun polishingContinuesFromTranscribing() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.TRANSCRIBING, 0.0)
        val at = p.value(1.5)
        p.setPhase(ProgressPhase.POLISHING, 1.5)
        assertEquals(at, p.value(1.5), 1e-5)
        assertTrue(p.value(2.5) > at)
        assertTrue(p.value(60.0) <= POLISH_TARGET + 1e-9)
        assertTrue(p.value(60.0) > 0.9)
    }

    @Test
    fun recognizingEasesStraightTowardsTheFinalTargetAndNeverGoesBack() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.RECOGNIZING, 0.0)
        assertEquals(0.0, p.value(0.0), 0.0)
        var last = 0.0
        var t = 0.0
        while (t < 30) {
            val v = p.value(t)
            assertTrue(v >= last - 1e-12)
            last = v
            t += 0.1
        }
        assertTrue(last <= RECOGNIZE_TARGET + 1e-9)
        assertTrue(last > 0.9)
    }

    @Test
    fun progressNeverGoesBackwards() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.TRANSCRIBING, 0.0)
        p.setPhase(ProgressPhase.POLISHING, 0.1)
        var last = 0.0
        var t = 0.1
        while (t < 10) {
            val v = p.value(t)
            assertTrue(v >= last - 1e-12)
            last = v
            t += 0.1
        }
    }

    @Test
    fun doneIsFullAndRepeatsDoNotRestart() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.RECOGNIZING, 0.0)
        val v = p.value(1.0)
        p.setPhase(ProgressPhase.RECOGNIZING, 1.0)
        assertEquals(v, p.value(1.0), 0.0)
        p.setPhase(ProgressPhase.DONE, 1.0)
        assertEquals(1.0, p.value(1.2), 0.0)
    }

    @Test
    fun startsFromZeroAfterANonProcessingPhase() {
        val p = ProgressEstimator()
        p.setPhase(ProgressPhase.DONE, 0.0)
        p.setPhase(ProgressPhase.IDLE, 1.0)
        p.setPhase(ProgressPhase.RECOGNIZING, 2.0)
        assertEquals(0.0, p.value(2.0), 0.0)
    }

    // ---- LevelSampler ---------------------------------------------------------------------------

    @Test
    fun silenceThenSpeechKeepsOlderSamplesNearZero() {
        val h = LevelHistory()
        val s = LevelSampler(h)
        s.setLevel(0.0, 0.0)
        var t = 0.0
        while (t < 2) {
            s.tick(t)
            t += 1 / 60.0
        }
        s.setLevel(0.8, t)
        val jump = t
        while (t < jump + 0.3) {
            s.tick(t)
            s.setLevel(0.8, t)
            t += 1 / 60.0
        }
        assertTrue(h.sampleAt(jump - 0.1) < 0.02)
        assertEquals(0.0, h.sampleAt(jump - 1), 0.0)
        assertTrue(h.sampleAt(t) > 0.7)
        val tr = buildTrace(h, t, 100)
        assertTrue(peak(tr.copyOfRange(40, 100)) < 0.15)
    }

    @Test
    fun aStallDecaysTowardsZero() {
        val s = LevelSampler(LevelHistory())
        s.setLevel(0.9, 0.0)
        assertEquals(0.9, s.effective(0.2), 1e-5)
        assertTrue(s.effective(0.6) < 0.9)
        assertTrue(s.effective(3.0) < 0.01)
    }

    @Test
    fun samplesAtASteadyCadence() {
        val h = LevelHistory()
        val s = LevelSampler(h)
        var t = 0.0
        while (t < 1) {
            s.tick(t)
            t += 1 / 60.0
        }
        assertTrue(h.size in 18..21)
    }

    // ---- Orb ------------------------------------------------------------------------------------

    @Test
    fun orbFillFollowsProgressAndCoreGrows() {
        val a = orbLook(0.2, 1.0)
        val b = orbLook(0.7, 1.0)
        assertEquals(0.2, a.fill, 1e-6)
        assertTrue(b.core > a.core)
        assertEquals(0.0, a.hot, 0.0)
        assertEquals(0.0, a.bloom, 0.0)
        assertEquals(1.0, orbLook(2.0, 1.0).fill, 0.0)
        assertEquals(0.0, orbLook(Double.NaN, 1.0).fill, 0.0)
    }

    @Test
    fun emptyOrbIsFlatFillingOrbWaves() {
        assertEquals(0.0, orbLook(0.0, 1.0).wave, 0.0)
        assertTrue(orbLook(0.5, 1.0).wave > 0)
        assertTrue(orbLook(0.5, 1.0).wave < 0.2)
    }

    @Test
    fun coreBreathesWhileProcessingAndHoldsWhenDone() {
        val cores = (0 until 40).map { orbLook(0.5, it * 0.05).core }
        assertTrue(cores.max() - cores.min() > 0.02)
        assertEquals(orbLook(1.0, 3.0, 0.5).core, orbLook(1.0, 4.0, 0.5).core, 0.0)
    }

    @Test
    fun doneCalmsTurnsWhiteHotAndBlooms() {
        assertEquals(0.0, orbLook(1.0, 1.0, 0.3).wave, 0.0)
        assertEquals(0.0, orbLook(1.0, 1.0, 0.0).hot, 0.0)
        assertEquals(1.0, orbLook(1.0, 1.0, 0.2).hot, 0.0)
        val top = orbLook(1.0, 1.0, BLOOM_RISE_SECS).bloom
        assertEquals(1.0, top, 1e-6)
        assertTrue(orbLook(1.0, 1.0, 0.02).bloom < top)
        assertTrue(orbLook(1.0, 1.0, 0.25).bloom < top)
        assertEquals(0.0, orbLook(1.0, 1.0, BLOOM_SECS).bloom, 0.0)
        assertEquals(0.0, orbLook(1.0, 1.0, 1.0).bloom, 0.0)
    }

    @Test
    fun doneTopsUpFromWhereItWas() {
        assertEquals(0.8, easeToFull(0.8, 0.0), 1e-6)
        assertEquals(1.0, easeToFull(0.8, DONE_FILL_SECS), 1e-6)
        var last = 0.8
        var d = 0.0
        while (d <= DONE_FILL_SECS) {
            val v = easeToFull(0.8, d)
            assertTrue(v >= last - 1e-12)
            last = v
            d += 0.01
        }
        assertEquals(1.0, easeToFull(0.0, 1.0), 0.0)
        assertEquals(1.0, orbLook(easeToFull(0.5, DONE_FILL_SECS), 0.0, DONE_FILL_SECS).fill, 1e-9)
    }

    @Test
    fun theWholeFinishFitsBeforeTheRecordSymbolReturns() {
        assertTrue(max(DONE_FILL_SECS, BLOOM_SECS) <= DONE_HOLD_SECS)
    }

    @Test
    fun ringGlowStaysInRangeAndRisesWithLevel() {
        for (i in 0 until 100) {
            val g = ringGlow(i / 100.0, i * 0.1)
            assertTrue(g in 0.0..1.0)
        }
        assertTrue(ringGlow(1.0, 0.0) > ringGlow(0.0, 0.0))
        assertEquals(1.0, ringGlow(1.0, 0.0), 1e-9)
    }

    @Test
    fun goldStopsMatchTheDesktop() {
        assertArrayEquals(
            longArrayOf(0xFFFFE680, 0xFFF7C52B, 0xFFEE9B1F, 0xFFE07A1F),
            GOLD_STOPS.map { it.second }.toLongArray(),
        )
        assertEquals(0xFF9B7BFF, RECORD_PURPLE)
    }
}
