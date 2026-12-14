package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.chant.aumnamahshivaya.testing.Shared
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.controlLight
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.dropLight
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.gustLight
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.lit
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.reached
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.Companion.threadPhase
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.State.IDLE
import app.chant.aumnamahshivaya.ui.setup.StartScreenLight.State.LIT
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The start screen's light comes and goes as iOS's, against values printed by running iOS's StartScreenLight. */
class StartScreenLightTest {
    private val timings = Shared.aum.timings

    private fun assertPassing(state: StartScreenLight.State, until: Double, passing: StartScreenLight.Passing) {
        assertEquals(state, passing.state)
        assertEquals(until, passing.until, 1e-9)
    }

    private fun assertLit(glow: Double, pass: Double, lit: Lit) {
        assertEquals(glow, lit.glow, 1e-9)
        assertEquals(pass, lit.pass, 1e-9)
    }

    @Test
    fun dropsLightTheScreenAsIOS() {
        assertPassing(IDLE, 2.85, dropLight(timings, since = 0.0))
        assertPassing(IDLE, 2.85, dropLight(timings, since = 2.8))
        assertPassing(LIT, 8.59, dropLight(timings, since = 2.9))
        assertPassing(LIT, 8.59, dropLight(timings, since = 8.0))
        assertPassing(IDLE, 11.25, dropLight(timings, since = 11.0))
        assertPassing(LIT, 16.99, dropLight(timings, since = 11.5))
        assertPassing(LIT, 35.39, dropLight(timings, since = 30.0))
    }

    @Test
    fun gustsLightTheScreenAsIOS() {
        assertPassing(IDLE, 4.0, gustLight(since = 0.0))
        assertPassing(LIT, 10.5, gustLight(since = 4.0))
        assertPassing(LIT, 10.5, gustLight(since = 10.4))
        assertPassing(IDLE, 16.6, gustLight(since = 10.6))
        assertPassing(LIT, 23.1, gustLight(since = 20.0))
    }

    @Test
    fun titleGathersAndPoursAsIOS() {
        // since → gather, pour, landed, thread
        val expected = listOf(
            2.9 to listOf(0.004672000000000009, 0.0, null, null),
            3.0 to listOf(0.14515200000000023, 0.0, null, null),
            3.2 to listOf(0.7045120000000008, 0.0, null, -0.3),
            3.4 to listOf(0.0, 0.68359375, null, -0.1),
            3.46 to listOf(0.0, 1.0, null, -0.04),
            3.5 to listOf(0.0, 0.0, 3.84, 0.0),
            3.8 to listOf(0.0, 0.0, 3.84, 0.3),
            4.0 to listOf(0.0, 0.0, 3.84, 0.5),
            4.2 to listOf(0.0, 0.0, 3.84, null),
            6.0 to listOf(0.0, 0.0, 3.84, null),
        )
        for ((since, values) in expected) {
            val light = dropLight(timings, since, only = null)
            assertEquals("gather at $since", values[0]!!, light.gather, 1e-9)
            assertEquals("pour at $since", values[1]!!, light.pour, 1e-9)
            assertNullableEquals("landed at $since", values[2], light.landed)
            assertNullableEquals("thread at $since", values[3], light.thread)
        }
    }

    @Test
    fun tappedDropPoursUntilItHasFallen() {
        val only = KindleLight.RestingDrop(setOff = 5.0, index = 2)
        dropLight(timings, since = 4.9, only).let {
            assertEquals(0.683593750000004, it.pour, 1e-9)
            assertNull(it.landed)
            assertEquals(-0.1, it.thread!!, 1e-9)
        }
        dropLight(timings, since = 5.1, only).let {
            assertEquals(0.8017492711370262, it.pour, 1e-9)
            assertEquals(5.34, it.landed!!, 1e-9)
            assertEquals(0.1, it.thread!!, 1e-9)
        }
        assertEquals(0.0, dropLight(timings, since = 5.5, only).pour, 1e-9)
    }

    @Test
    fun threadShowsAroundEachDrop() {
        assertNull(threadPhase(since = 2.0, last = null, next = 3.5))
        assertNull(threadPhase(since = 3.0, last = null, next = 3.5))
        assertEquals(-0.3, threadPhase(since = 3.2, last = null, next = 3.5)!!, 1e-9)
        assertEquals(0.59, threadPhase(since = 4.09, last = 3.5, next = 11.9)!!, 1e-9)
        assertNull(threadPhase(since = 4.2, last = 3.5, next = 11.9))
        assertNull(threadPhase(since = 4.0, last = null, next = null))
    }

    @Test
    fun landingReachesTheControlsAsIOS() {
        assertLit(0.0, -1.236666666666667, reached(since = 4.0, landed = 3.84, at = 300.0))
        assertLit(0.0, -0.4366666666666674, reached(since = 4.6, landed = 3.84, at = 300.0))
        assertLit(0.14698032407407344, 0.09666666666666639, reached(since = 5.0, landed = 3.84, at = 300.0))
        // above the linga's foot, it arrives at once
        assertLit(0.0032592592592594026, 0.013333333333333641, reached(since = 4.0, landed = 3.84, at = -50.0))
        assertLit(1.0, 0.68, reached(since = 4.5, landed = 3.84, at = -50.0))
        assertLit(0.29423196844477795, 2.68, reached(since = 6.0, landed = 3.84, at = -50.0))
        assertLit(0.0, -1.0, reached(since = 4.0, landed = null, at = 10.0))
    }

    @Test
    fun controlTakesTheBrighterLight() {
        val wave = ChantChange(0.0, Size(402f, 874f), Offset(0.5f, 0.62f), ChantChange.Effect.CROWN)
        // no change under way: the landing's alone, 0.28 of 874 dp below the linga
        assertLit(0.0, -0.20633333333333326, controlLight(0.74, since = 4.6, change = 60.0, landed = 3.84, wave))
        // the wave passing, brighter
        val passing = lit(since = 1.9, arrive = wave.arrival(0.74))
        assertEquals(passing, controlLight(0.74, since = 4.6, change = 1.9, landed = 3.84, wave))
        // the wave gone by (past the change's glow): the landing's again
        assertEquals(
            reached(since = 4.6, landed = 3.84, at = 0.28 * 874),
            controlLight(0.74, since = 4.6, change = ChantSwitch.glowDuration, landed = 3.84, wave),
        )
    }

    private fun assertNullableEquals(message: String, expected: Double?, actual: Double?) {
        if (expected == null) assertNull(message, actual) else assertEquals(message, expected, actual!!, 1e-9)
    }
}
