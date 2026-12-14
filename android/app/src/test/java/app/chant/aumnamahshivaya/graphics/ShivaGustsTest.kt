package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.testing.Shared
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Shiva's gusts on the start screen come when iOS's do, against values printed by running iOS's ShivaGusts. */
class ShivaGustsTest {
    @Test
    fun gustsComeAsIOS() {
        assertEquals(ShivaGusts.Around(null, 4.0), ShivaGusts.around(0.0))
        assertEquals(ShivaGusts.Around(null, 4.0), ShivaGusts.around(3.9))
        assertEquals(ShivaGusts.Around(4.0, 16.6), ShivaGusts.around(4.0))
        val later = ShivaGusts.around(20.0)
        assertEquals(16.6, later.last!!, 1e-9)
        assertEquals(32.4, later.next, 1e-9)
        val long = ShivaGusts.around(130.0)
        assertEquals(117.7, long.last!!, 1e-9)
        assertEquals(130.3, long.next, 1e-9)
        assertNull(ShivaGusts.around(1.0).last)
    }

    @Test
    fun ageLastsTheGustsSpan() {
        assertEquals(-1.0, ShivaGusts.age(0.0), 0.0)
        assertEquals(0.0, ShivaGusts.age(4.0), 1e-9)
        assertEquals(6.4, ShivaGusts.age(10.4), 1e-9)
        assertEquals(-1.0, ShivaGusts.age(10.6), 0.0)
        assertEquals(0.1, ShivaGusts.age(16.7), 1e-9)
        assertEquals(3.4, ShivaGusts.age(20.0), 1e-9)
        assertEquals(-1.0, ShivaGusts.age(130.0), 0.0)
    }

    @Test
    fun waveReachesTheControlsAsIOS() {
        val tuning = Shared.kailash
        assertEquals(554.0 / 1536.0, ShivaGusts.summitY(tuning), 1e-12)
        assertEquals(1.8966145833333332, ShivaGusts.arrival(atY = 0.62, tuning), 1e-9)
        assertEquals(2.4966145833333333, ShivaGusts.arrival(atY = 0.74, tuning), 1e-9)
        assertEquals(3.296614583333333, ShivaGusts.arrival(atY = 0.9, tuning), 1e-9)
        assertEquals(-0.12, ShivaGusts.reach(age = 0.0), 1e-12)
        assertEquals(0.2, ShivaGusts.reach(age = 1.6), 1e-12)
    }
}
