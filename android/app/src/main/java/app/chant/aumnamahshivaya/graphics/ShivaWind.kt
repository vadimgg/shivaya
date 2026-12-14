package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.animation.smoothstep

/** The wind at one point in the chant. The return of the drums adds two gusts 4.16 and 4.76 seconds into a phrase. */
internal data class ShivaWind(val push: Double, val swept: Double) {
    companion object {
        val calm = ShivaWind(0.0, 0.0)

        private data class Gust(val start: Double, val crest: Double, val ease: Double, val rest: Double, val gain: Double)

        private val gusts = listOf(
            Gust(-6.84, -5.45, -4.65, -2.75, 0.19),
            Gust(-4.85, 0.85, 1.85, 3.05, 0.60),
            Gust(4.16, 5.01, 7.08, 10.25, 0.36),
            Gust(4.76, 6.67, 7.08, 10.25, 0.64),
        )

        fun at(time: Double, phraseIndex: Int): ShivaWind {
            var push = 0.0
            var swept = 0.0
            for (gust in gusts) {
                push += gust.gain * (smoothstep(gust.start, gust.crest, time) - smoothstep(gust.ease, gust.rest, time))
                val distance = travel(time, gust.start, gust.crest) - travel(time, gust.ease, gust.rest)
                val cycle = 0.5 * (gust.ease + gust.rest - gust.start - gust.crest)
                swept += gust.gain * (distance + phraseIndex * cycle)
            }
            return ShivaWind(push, swept)
        }

        /** Integrates the easing of the wind so the snow keeps its distance as a gust subsides. */
        private fun travel(time: Double, start: Double, end: Double): Double {
            val progress = ((time - start) / (end - start)).coerceIn(0.0, 1.0)
            return (end - start) * progress * progress * progress * (1 - 0.5 * progress) +
                (time - end).coerceAtLeast(0.0)
        }
    }
}
