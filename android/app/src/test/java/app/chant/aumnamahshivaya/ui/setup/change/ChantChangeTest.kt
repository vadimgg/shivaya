package app.chant.aumnamahshivaya.ui.setup.change

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** The chant change's crown reveal and the wave's arrivals, against values printed by running iOS's ChantChange. */
class ChantChangeTest {
    private val size = Size(402f, 874f)
    private val origin = Offset(0.5f, 0.62f)

    private fun crown(since: Double) = ChantChange(since, size, origin, ChantChange.Effect.CROWN)

    @Test
    fun effectsKeepTheirNumbers() {
        assertEquals(3.8, ChantChange.Effect.CROWN.duration, 0.0)
        assertEquals(0.0, ChantChange.Effect.CROWN.titleDelay, 0.0)
        assertEquals(1.0, ChantChange.Effect.CROWN.titlePace, 0.0)
        assertEquals(3.25, ChantChange.Effect.SNOW.duration, 0.0)
        assertEquals(1.3975, ChantChange.Effect.SNOW.titleDelay, 1e-12)
        assertEquals(0.46, ChantChange.Effect.SNOW.titlePace, 0.0)
    }

    @Test
    fun crownRevealOpensAsIOS() {
        // since → radius, feather, sky, stars (fractions of the height, as KailashRenderer.Reveal takes them)
        val ios = mapOf(
            0.0 to listOf(0.0, 0.28, 0.0, 0.0),
            1.0 to listOf(0.1518839858892062, 0.28, 0.010368000000000002, 0.0),
            1.9 to listOf(0.47063933303822747, 0.28, 0.3810239999999999, 0.07407407407407406),
            3.0 to listOf(0.8420398960539933, 0.28, 0.946688, 0.7718928841377822),
            5.0 to listOf(0.941278666076455, 0.28, 1.0, 1.0),
        )
        for ((since, values) in ios) {
            val reveal = crown(since).kailashReveal
            val got = listOf(reveal.radius, reveal.feather, reveal.sky, reveal.stars)
            for ((expected, actual) in values.zip(got)) assertEquals("at $since s", expected, actual.toDouble(), 1e-5)
            assertEquals(origin, reveal.origin)
        }
    }

    @Test
    fun waveArrivesAsIOS() {
        val crown = crown(0.0)
        assertEquals(0.9578000171153054, crown.arrival(atY = 0.62), 1e-5)
        assertEquals(1.3387137675340615, crown.arrival(atY = 0.74), 1e-5)
        assertEquals(1.5059106606144308, crown.arrival(atY = 0.8), 1e-5)
        assertEquals(1.7696007663777433, crown.arrival(atY = 0.9), 1e-5)
        val snow = ChantChange(0.0, size, origin, ChantChange.Effect.SNOW)
        assertEquals(1.5418, snow.arrival(atY = 0.74), 1e-5)
        assertEquals(1.6042, snow.arrival(atY = 0.9), 1e-5)
    }

    @Test
    fun timeToAFractionInvertsTheEasing() {
        assertEquals(1.9, crown(0.0).time(to = 0.5), 1e-12)
        assertEquals(3.8, crown(0.0).time(to = 2.0), 1e-12)
        assertEquals(0.5, crown(1.9).easedProgress, 1e-12)
    }
}
