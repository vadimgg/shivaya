package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.testing.Shared
import org.junit.Assert.assertEquals
import org.junit.Test

/** AumTuning's reading of the shared aum.json, the file both apps load: the values iOS's tuning has from it too. */
class AumTuningTest {
    @Test
    fun readsTheFillAndTheRestingRiseFromTheSharedFile() {
        val tuning = Shared.aum
        assertEquals(1.15, tuning.fill, 0.0)
        assertEquals(3.5, tuning.timings.restingRise, 0.0)
    }
}
