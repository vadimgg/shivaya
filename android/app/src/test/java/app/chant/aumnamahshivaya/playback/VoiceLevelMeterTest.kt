package app.chant.aumnamahshivaya.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** The voice's level as the sky follows it: smoothed, rising quickly and falling slowly, as iOS's. */
class VoiceLevelMeterTest {
    @Test
    fun risesQuicklyAndFallsSlowly() {
        assertEquals(0.25, VoiceLevelMeter.smoothed(0.0, 1.0, 1.0), 1e-12)
        assertEquals(0.94, VoiceLevelMeter.smoothed(1.0, 0.0, 1.0), 1e-12)
    }

    @Test
    fun followsTheTimeSinceLastAsked() {
        // two 60ths at once come to the same as one and then another
        val once = VoiceLevelMeter.smoothed(0.1, 0.9, 2.0)
        val twice = VoiceLevelMeter.smoothed(VoiceLevelMeter.smoothed(0.1, 0.9, 1.0), 0.9, 1.0)
        assertEquals(twice, once, 1e-12)
        assertEquals(0.1 + 0.8 * (1 - 0.75 * 0.75), once, 1e-12)
    }

    @Test
    fun diesAwayWhenNotPlaying() {
        assertEquals(0.5 * 0.81, VoiceLevelMeter.smoothed(0.5, null, 2.0), 1e-12)
        assertEquals(0.5, VoiceLevelMeter.smoothed(0.5, null, 0.0), 1e-12)
    }
}
