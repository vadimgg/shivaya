package app.chant.aumnamahshivaya.ui.setup

import app.chant.aumnamahshivaya.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

/** As iOS's ReelTests. */
class ReelTest {
    /** The count panel's reel, as the user is judging it. */
    private val reel = CountPanelScreen.reel

    @Test
    fun places() {
        assertEquals(0.0, reel.position(0.0), 0.0)
        assertEquals(78.0, reel.position(1.0), 0.0)
        assertEquals(-78.0, reel.position(-1.0), 0.0)
        assertEquals(126.0, reel.position(2.0), 0.0)
        assertEquals(39.0, reel.position(0.5), 0.0)
        for (offset in listOf(-3.5, -1.0, -0.25, 0.0, 0.6, 1.0, 2.75)) {
            assertEquals("places undoes position", offset, reel.places(reel.position(offset)), 1e-9)
        }
    }

    @Test
    fun sizeAndFade() {
        assertEquals(1.0, reel.scale(0.0), 0.0)
        assertEquals(0.45, reel.scale(1.0), 1e-9)
        assertEquals(0.42, reel.scale(2.0), 1e-9)
        assertEquals("no smaller than 0.8 of the next", 0.36, reel.scale(20.0), 1e-9)
        assertEquals(1.0, reel.opacity(0.0), 0.0)
        assertEquals(0.55, reel.opacity(1.0), 1e-9)
        assertEquals(0.42, reel.opacity(2.0), 1e-9)
        assertEquals(0.42, reel.opacity(-2.0), 1e-9)
        assertEquals("the least it keeps", 0.1, reel.opacity(10.0), 1e-9)
    }

    /**
     * The start screen's wheel on its reel, as it was drawn before it had one: 104 dp a place, its size and fade easing
     * to the next place and held beyond it.
     */
    @Test
    fun wheelAsBefore() {
        val wheel = Reel(Tokens.Layout.Setup.wheelReel)
        var offset = -1.69
        while (offset <= 1.69 + 1e-9) {
            val d = min(abs(offset), 1.0)
            assertEquals(104 * offset, wheel.position(offset), 1e-9)
            assertEquals(1 - 0.62 * d, wheel.scale(offset), 1e-9)
            assertEquals(1 - 0.8 * d, wheel.opacity(offset), 1e-9)
            assertEquals(offset, wheel.places(104 * offset), 1e-9)
            offset += 0.01
        }
    }
}
