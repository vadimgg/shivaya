package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.testing.Shared
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The voice's level through the loop: looked up at the nearest sixtieth, wrapping at the loop's end. */
class LoopLevelTest {
    private val tiny = """{"duration": 0.05, "perSecond": 60, "scale": 255, "levels": [0, 51, 255]}"""

    @Test
    fun looksUpTheNearestSixtieth() {
        val level = requireNotNull(LoopLevel.parse(tiny))
        assertEquals(0.0, level.at(0.0), 1e-9)
        assertEquals(0.2, level.at(1 / 60.0), 1e-6)
        assertEquals(0.2, level.at(1.4 / 60), 1e-6)
        assertEquals(1.0, level.at(1.6 / 60), 1e-6)
    }

    @Test
    fun wrapsAtTheLoopsEnd() {
        val level = requireNotNull(LoopLevel.parse(tiny))
        assertEquals(0.0, level.at(0.05), 1e-9)                 // the next loop's start
        assertEquals(0.2, level.at(0.05 + 1 / 60.0), 1e-6)
        assertEquals(1.0, level.at(3 * 0.05 + 2 / 60.0), 1e-6)
        assertEquals(0.0, level.at(0.0499), 1e-9)               // nearer the next loop's start than the last value
    }

    @Test
    fun readsTheSharedFile() {
        val level = requireNotNull(LoopLevel.parse(Shared.text("chant-assets/chant-loop-level.json")))
        val timeline = Shared.timeline("chant-loop")
        // the voice sounds a moment after the first "Aum", and the loop's end reaches back into its start
        val aum = timeline.cycle(index = 0)!!.aum
        assert(level.at(aum + 0.3) > 0.5) { "the voice at the first Aum" }
        assertEquals(level.at(1.0), level.at(timeline.duration + 1.0), 1e-9)
    }

    @Test
    fun rejectsAMalformedFile() {
        assertNull(LoopLevel.parse("""{"duration": 1, "perSecond": 60, "scale": 255, "levels": []}"""))
        assertNull(LoopLevel.parse("""{"levels": [1]}"""))
    }
}
