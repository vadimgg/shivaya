package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.testing.PlayerSpy
import app.chant.aumnamahshivaya.testing.SESSION_NOW
import app.chant.aumnamahshivaya.testing.TestTimelines
import app.chant.aumnamahshivaya.testing.sessionWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The debug launch's shortcuts: straight to the closing screen, or begun and jumped, or held at a moment. */
class ChantSessionDebugTest {
    @Test
    fun debugLaunchClosesWithItsCountOrBeginsAndJumps() {
        val closing = sessionWith(PlayerSpy())
        closing.debugPlan(Chant.AUM_NAMAH_SHIVAYA, null)
        closing.debugAutostart(closing = 3, freeze = null, autostart = null, muted = false)
        assertEquals(
            Phase.Closing(ChantSession.Result(Chant.AUM_NAMAH_SHIVAYA, 3, TestTimelines.aum.duration(count = 3), SESSION_NOW)),
            closing.phase.value,
        )

        val player = PlayerSpy()
        val started = sessionWith(player)
        started.debugPlan(null, Measure.MINUTES)
        started.debugAutostart(closing = null, freeze = null, autostart = 15.0, muted = true)
        assertNull("the loop", player.run?.limit)
        assertEquals(15.0 to 0f, player.jump)

        val frozen = PlayerSpy()
        sessionWith(frozen).debugAutostart(closing = null, freeze = 42.0, autostart = null, muted = false)
        assertEquals("begun, and held at that moment", 42.0, frozen.frozenAt)
    }
}
