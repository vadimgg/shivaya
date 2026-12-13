package app.chant.aumnamahshivaya.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PresentationClockTest {
    @Test
    fun stepsInPlayerPositionDoNotMoveAnAnimationBackwardOrForward() {
        val presentation = PresentationClock()
        val positions = listOf(0.0, 0.0, 0.0, 0.256, 0.256, 0.256, 0.512, 0.512)
        for ((i, seconds) in positions.withIndex()) {
            val now = i * 100_000_000L
            val reading = presentation.read(PlaybackClock(seconds, now, true))
            assertEquals(i * 0.1, reading.elapsed, 1e-9)
            assertEquals(i * 0.1 + 0.033, reading.elapsedAt(now + 33_000_000L), 1e-9)
        }
    }

    @Test
    fun pausesHoldThePictureAndASeekStartsAtTheNewPosition() {
        val presentation = PresentationClock()
        presentation.read(PlaybackClock(10.0, 0L, true))
        val paused = presentation.read(PlaybackClock(10.0, 175_000_000L, false))
        assertEquals(10.175, paused.elapsedAt(4_000_000_000L), 1e-9)
        val resumed = presentation.read(PlaybackClock(10.0, 4_000_000_000L, true))
        assertEquals(10.275, resumed.elapsedAt(4_100_000_000L), 1e-9)
        presentation.reset()
        assertEquals(25.0, presentation.read(PlaybackClock(25.0, 5_000_000_000L, true)).elapsed, 1e-9)
    }

    @Test
    fun sustainedDriftAdjustsRateWithoutDiscontinuity() {
        val presentation = PresentationClock()
        presentation.read(PlaybackClock(0.0, 0L, true))
        val reading = presentation.read(PlaybackClock(1.6, 1_000_000_000L, true))
        assertEquals(1.0, reading.elapsed, 1e-9)
        assertEquals(1.08, reading.rate, 1e-9)
        assertEquals(1.108, reading.elapsedAt(1_100_000_000L), 1e-9)
    }
}
