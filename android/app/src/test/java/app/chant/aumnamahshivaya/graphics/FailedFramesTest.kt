package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.graphics.SkyView.Drawn
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sky that can't draw stops asking for frames after a few failures, until something changes. */
class FailedFramesTest {
    @Test
    fun givesUpAfterThreeFailuresInARow() {
        val failures = FailedFrames()
        assertFalse(failures.after(Drawn.FAILED))
        assertFalse(failures.after(Drawn.FAILED))
        assertTrue("it gives up with the third", failures.after(Drawn.FAILED))
        assertTrue(failures.gaveUp)
        assertFalse("and says so once", failures.after(Drawn.FAILED))
    }

    @Test
    fun aDrawnFrameClearsTheCount() {
        val failures = FailedFrames()
        failures.after(Drawn.FAILED)
        failures.after(Drawn.FAILED)
        failures.after(Drawn.DRAWN)
        failures.after(Drawn.FAILED)
        failures.after(Drawn.FAILED)
        assertFalse(failures.gaveUp)
    }

    @Test
    fun aRendererStillLoadingNeverGivesUp() {
        val failures = FailedFrames()
        repeat(600) { assertFalse(failures.after(Drawn.WAITING)) }
        assertFalse(failures.gaveUp)
    }

    @Test
    fun aChangeTriesAgain() {
        val failures = FailedFrames()
        repeat(3) { failures.after(Drawn.FAILED) }
        failures.forget()
        assertFalse(failures.gaveUp)
    }
}
