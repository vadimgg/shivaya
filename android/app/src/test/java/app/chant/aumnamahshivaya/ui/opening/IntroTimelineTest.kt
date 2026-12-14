package app.chant.aumnamahshivaya.ui.opening

import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.BREATH
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.BREATH_PEAK
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.ENTRANCE
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.GLIDE
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.GLOW_FADE
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.GRACE
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.HOLD
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.LEAVING
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.PEAK
import app.chant.aumnamahshivaya.ui.opening.IntroTimeline.QUIET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The intro's timeline (IntroTimeline): a glow that never jumps, leaving only where it is natural, and a whole exit. */
class IntroTimelineTest {
    private val millisecond = 0.001

    /** The intro's whole glow, from its start, when it leaves at `at` (or never). */
    private fun glow(time: Double, at: Double? = null): Double =
        if (at == null || time < at) IntroTimeline.glow(time)
        else IntroTimeline.leavingGlow(IntroTimeline.glow(at), IntroTimeline.glowSlope(at), time - at)

    /** The largest change of `value` from one millisecond to the next over `from` … `to`. */
    private fun largestStep(from: Double, to: Double, value: (Double) -> Double): Double {
        var largest = 0.0
        var time = from
        var last = value(time)
        while (time < to) {
            time += millisecond
            val next = value(time)
            largest = maxOf(largest, abs(next - last))
            last = next
        }
        return largest
    }

    @Test
    fun glowHoldsTheSplashsLookThenSwellsToItsPeakAndSettles() {
        assertEquals(0.0, IntroTimeline.glow(0.0), 1e-9)
        assertEquals(0.0, IntroTimeline.glow(HOLD), 1e-9)
        assertEquals(1.0, IntroTimeline.glow(PEAK), 1e-6)
        assertEquals(QUIET, IntroTimeline.glow(ENTRANCE), 1e-6)
        assertEquals(BREATH_PEAK, IntroTimeline.glow(ENTRANCE + BREATH / 2), 1e-6)
        assertEquals(QUIET, IntroTimeline.glow(ENTRANCE + BREATH), 1e-6)
    }

    @Test
    fun glowNeverJumpsWhileItPlays() {
        // the steepest an eased swell can go, a millisecond at a time, with room to spare
        assertTrue(largestStep(0.0, ENTRANCE + 3 * BREATH) { IntroTimeline.glow(it) } < 0.004)
    }

    @Test
    fun glowStandsStillWhereTheIntroMayWaitToLeave() {
        val still = listOf(PEAK, ENTRANCE) + (1..4).map { ENTRANCE + it * BREATH / 2 }
        for (time in still) assertEquals("at $time", 0.0, IntroTimeline.glowSlope(time), 0.02)
    }

    @Test
    fun glowSlopeIsHowFastTheGlowChanges() {
        var time = 0.05
        while (time < ENTRANCE + 2 * BREATH) {
            val measured = (IntroTimeline.glow(time + millisecond) - IntroTimeline.glow(time - millisecond)) / (2 * millisecond)
            assertEquals("at $time", measured, IntroTimeline.glowSlope(time), 0.05)
            time += 0.037
        }
    }

    @Test
    fun aQuickLoadLeavesAtTheSwellsPeak() {
        assertEquals(PEAK, IntroTimeline.leavesAt(0.0), 1e-9)
        assertEquals(PEAK, IntroTimeline.leavesAt(0.31), 1e-9)
        assertEquals(PEAK, IntroTimeline.leavesAt(PEAK), 1e-9)
    }

    @Test
    fun aLoadReadyAsTheGlowSettlesLeavesAtOnce() {
        val ready = PEAK + 0.2
        assertEquals(ready, IntroTimeline.leavesAt(ready), 1e-9)
        assertEquals(ENTRANCE, IntroTimeline.leavesAt(ENTRANCE), 1e-9)
    }

    @Test
    fun aSlowLoadLeavesWhereABreathStandsStill() {
        val half = BREATH / 2
        // just after a still point: at once
        assertEquals(ENTRANCE + 0.1, IntroTimeline.leavesAt(ENTRANCE + 0.1), 1e-9)
        assertEquals(ENTRANCE + half + GRACE, IntroTimeline.leavesAt(ENTRANCE + half + GRACE), 1e-9)
        // mid-breath: at its peak, or its trough
        assertEquals(ENTRANCE + half, IntroTimeline.leavesAt(ENTRANCE + GRACE + 0.01), 1e-9)
        assertEquals(ENTRANCE + 2 * half, IntroTimeline.leavesAt(ENTRANCE + half + 0.9), 1e-9)
        assertEquals(ENTRANCE + 4 * half, IntroTimeline.leavesAt(ENTRANCE + 3 * half + 0.5), 1e-9)
    }

    @Test
    fun itNeverLeavesBeforeTheScreenIsReadyNorWaitsLongerThanHalfABreath() {
        var ready = 0.0
        while (ready < ENTRANCE + 4 * BREATH) {
            val at = IntroTimeline.leavesAt(ready)
            assertTrue("ready $ready, leaves $at", at >= ready)
            assertTrue("ready $ready, leaves $at", at - ready <= maxOf(PEAK, BREATH / 2 - GRACE) + 1e-9)
            ready += 0.013
        }
    }

    @Test
    fun theGlowSettlesToNoneWithoutAJumpWhereverItLeaves() {
        var ready = 0.0
        while (ready < ENTRANCE + 2 * BREATH) {
            val at = IntroTimeline.leavesAt(ready)
            assertTrue("leaving at $at", largestStep(0.0, at + GLOW_FADE + 0.2) { glow(it, at) } < 0.004)
            assertEquals("leaving at $at", 0.0, glow(at + GLOW_FADE, at), 1e-9)
            ready += 0.11
        }
    }

    @Test
    fun theLeavingGlowCarriesOnFromWhereItWasGoing() {
        assertEquals(0.7, IntroTimeline.leavingGlow(0.7, -0.5, 0.0), 1e-9)
        val slope = (IntroTimeline.leavingGlow(0.7, -0.5, millisecond) - 0.7) / millisecond
        assertEquals(-0.5, slope, 0.01)
        assertEquals(0.0, IntroTimeline.leavingGlow(0.7, -0.5, GLOW_FADE), 1e-9)
        assertEquals(0.0, IntroTimeline.leavingGlow(0.7, -0.5, GLOW_FADE + 1), 1e-9)
        // settling steeply, it never goes below none
        var since = 0.0
        while (since < GLOW_FADE) {
            assertTrue(IntroTimeline.leavingGlow(0.5, -3.0, since) >= 0)
            since += 0.01
        }
    }

    @Test
    fun theRimGlidesFromStillnessOntoTheStartScreens() {
        assertEquals(0.0, IntroTimeline.glide(0.0), 1e-6)
        assertEquals(1.0, IntroTimeline.glide(GLIDE), 1e-6)
        assertTrue(IntroTimeline.glide(0.05) < 0.01)
        var since = 0.0
        var last = 0.0
        while (since <= GLIDE) {
            val glided = IntroTimeline.glide(since)
            assertTrue(glided >= last - 1e-6)
            last = glided
            since += 0.01
        }
    }

    @Test
    fun theLinesComeInOneAfterAnotherFromTheTop() {
        for (line in IntroLine.entries) assertEquals(1.0, IntroTimeline.lineAway(line, 0.0), 1e-9)
        var since = 0.0
        while (since < LEAVING) {
            val away = IntroLine.entries.map { IntroTimeline.lineAway(it, since) }
            assertEquals("at $since", away.sorted(), away)
            since += 0.02
        }
    }

    @Test
    fun theStartScreenStandsWholeOnceTheIntroHasLeft() {
        assertEquals(1.0, IntroTimeline.glide(LEAVING), 1e-6)
        assertEquals(1.0, IntroTimeline.crossfade(LEAVING), 1e-6)
        for (line in IntroLine.entries) assertEquals(0.0, IntroTimeline.lineAway(line, LEAVING), 1e-6)
        assertTrue(GLOW_FADE <= LEAVING)
    }
}
