package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the lock screen and the notifications say of a session's phase, in iOS's card's words. */
class ChantActivityViewsTest {
    private val finite = ChantActivityAttributes(Chant.AUM_NAMAH_SHIVAYA, run = 7, total = 108)
    private val looping = ChantActivityAttributes(Chant.SHIVA_SHIVA, run = 8, total = null)

    @Test
    fun eachPhaseInTheCardsWords() {
        assertEquals("27 of 108 rounds", ContentState(Phase.Chanting(1_800.0), 27).line(finite))
        assertEquals("chanting · 1 round", ContentState(Phase.Chanting(null), 1).line(looping))
        assertEquals("28:14 paused · 27 of 108 rounds", ContentState(Phase.Paused(1_694.0, 1_800.0), 27).line(finite))
        assertEquals("1:04:12 paused · 27 rounds", ContentState(Phase.Paused(3_852.0, null), 27).line(looping))
        assertEquals("in meditation · 108 rounds · Shanti", ContentState(Phase.Meditating(0), 108).line(finite))
        assertEquals("21:04 chanted · 108 rounds · Shanti", ContentState(Phase.Complete(1_263.6), 108).line(finite))
        assertEquals("1 round · Shanti", ContentState(Phase.Complete(9.0), 1).roundsLine(finite))
    }
}
