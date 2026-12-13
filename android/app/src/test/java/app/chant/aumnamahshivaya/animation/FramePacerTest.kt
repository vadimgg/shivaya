package app.chant.aumnamahshivaya.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The frames taken at a rate from a display's own, as iOS's TimelineView takes them (frameTime) and as a sky's view
 * takes its light's 60 or 30 a second (SkyView).
 */
class FramePacerTest {
    /** How many of `seconds` of a `hertz` display's frames are taken at `perSecond` (none: every frame). */
    private fun taken(hertz: Int, perSecond: Int?, seconds: Int = 1): Int {
        val pacer = FramePacer()
        val interval = perSecond?.let { 1_000_000_000L / it } ?: 0L
        val start = 5_000_000_000L
        return (0 until hertz * seconds).count { pacer.isDue(start + it * 1_000_000_000L / hertz, interval) }
    }

    @Test
    fun takesTheLightsRateFromCommonDisplays() {
        assertEquals(30, taken(60, 30))
        assertEquals(60, taken(60, 60))
        assertEquals(30, taken(90, 30))
        assertEquals(60, taken(90, 60))
        assertEquals(30, taken(120, 30))
        assertEquals(60, taken(120, 60))
        assertEquals(60, taken(144, 60))
    }

    @Test
    fun sixtyAndThirtyOnEveryDisplayOverTime() {
        for (hertz in listOf(60, 90, 120, 144)) {
            for (fps in listOf(60, 30)) {
                assertEquals("$fps a second on $hertz Hz", fps * 10.0, taken(hertz, fps, seconds = 10).toDouble(), 1.0)
            }
        }
    }

    @Test
    fun withNoIntervalTakesEveryFrame() {
        assertEquals(90, taken(90, null))
    }

    @Test
    fun sixtyOnNinetyHertzIsTwoFramesInThree() {
        val pacer = FramePacer()
        val taken = (0 until 9).map { pacer.isDue(it * 1_000_000_000L / 90, 1_000_000_000L / 60) }
        assertEquals(listOf(true, false, true, true, false, true, true, false, true), taken)
    }

    @Test
    fun aLateFrameStartsTheCountAgain() {
        val pacer = FramePacer()
        val interval = 33_333_333L
        assertTrue(pacer.isDue(0, interval))
        assertTrue(pacer.isDue(1_000_000_000, interval))          // a second later (the app was away): taken
        assertFalse(pacer.isDue(1_016_666_667, interval))         // the next frame isn't due before an interval more
        assertTrue(pacer.isDue(1_033_333_333, interval))
    }

    @Test
    fun aDeadlineFallenBehindStartsAgain() {
        val pacer = FramePacer()
        val frame = 1_000_000_000L / 60
        assertTrue(pacer.isDue(0, frame))
        // the GL thread was busy for a few frames: one frame is taken, not all those missed at once
        assertTrue(pacer.isDue(5 * frame, frame))
        assertFalse(pacer.isDue(5 * frame + frame / 2, frame))
        assertTrue(pacer.isDue(6 * frame, frame))
    }

    @Test
    fun aChangeTakesTheNextFrame() {
        val pacer = FramePacer()
        val interval = 1_000_000_000L / 30
        assertTrue(pacer.isDue(0, interval))
        assertFalse(pacer.isDue(1_000_000_000L / 60, interval))
        pacer.forget()
        assertTrue(pacer.isDue(1_000_000_000L / 60, interval))
    }
}
