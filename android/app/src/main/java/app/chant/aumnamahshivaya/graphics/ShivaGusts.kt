package app.chant.aumnamahshivaya.graphics

import kotlin.math.abs

/**
 * Shiva Shiva's start screen, now and then, as Aum's has its drops: the wind gusts at Kailash's summit and the snow
 * streaming off it swells brighter; then a wave of moonlight leaves the summit, runs down over the snow and the ridges
 * (Kailash.glsl), and on down the screen through the number, its words and Begin (SetupScreen), lighting them as Aum's
 * landing light does. Unevenly, and a little further apart than Aum's drops: the mountain's slower time (iOS's
 * ShivaGusts).
 */
internal object ShivaGusts {
    /**
     * Kailash's summit (kailash.json's, as the shader's SUMMIT) as a fraction of the screen's height, which the picture
     * fills (iOS's `summitY`, read from `tuning` as Android loads it from the assets).
     */
    fun summitY(tuning: KailashTuning): Double = tuning.summit[1] / tuning.canvas[1]

    /** The wave leaves the summit `lead` s after its gust rises, and travels `speed` screen heights a second. */
    const val lead = 0.6
    const val speed = 0.2

    /** From a gust rising until the last of its light has settled on Begin. */
    const val span = 6.5
    private const val first = 4.0
    private val gaps = UnevenGaps(doubleArrayOf(12.6, 15.8, 11.4, 17.2, 13.7, 16.3, 11.9, 14.8))

    /** The latest gust to rise by some moment (null before the first), and the next. */
    data class Around(val last: Double?, val next: Double)

    /**
     * The latest gust to rise by `since` (seconds into the screen), if any, and the next. Whole cycles of gaps are
     * jumped over (UnevenGaps), so it costs the same however long the screen has sat there.
     */
    fun around(since: Double): Around {
        val skipped = gaps.skippable(since, first)
        var at = first + skipped * gaps.cycle
        var k = skipped * gaps.size
        var last = Double.NaN                                       // unboxed: none yet
        while (at <= since) {
            last = at
            at += gaps[k]
            k += 1
        }
        return Around(if (last.isNaN()) null else last, at)
    }

    /** Seconds since the latest gust rose, while its light lasts; otherwise −1. */
    fun age(since: Double): Double {
        val last = around(since).last ?: return -1.0
        return if (since - last < span) since - last else -1.0
    }

    /** How far the wave has gone from the summit `age` s after its gust rose (screen heights; negative before it leaves). */
    fun reach(age: Double): Double = (age - lead) * speed

    /** When the wave reaches something at `atY` (a fraction of the screen's height): seconds after its gust rose. */
    fun arrival(atY: Double, tuning: KailashTuning): Double = lead + abs(atY - summitY(tuning)) / speed
}
