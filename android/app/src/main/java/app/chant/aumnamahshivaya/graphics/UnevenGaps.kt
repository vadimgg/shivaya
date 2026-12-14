package app.chant.aumnamahshivaya.graphics

import kotlin.math.floor

/**
 * The gaps between a start screen's drops or gusts (KindleLight.restingDrops, ShivaGusts.around): uneven, so never a
 * beat, and repeating in a cycle. Held as one array made once, and a way to jump over the whole cycles before a moment,
 * so asking for it costs the same however long the screen has sat still.
 */
internal class UnevenGaps(private val gaps: DoubleArray) {
    /** How many gaps make up one cycle. */
    val size: Int get() = gaps.size

    /** How long one cycle is: the gaps added up. */
    val cycle: Double = gaps.sum()

    /** The gap after the `k`th event (the cycle begins again after the last). */
    operator fun get(k: Int): Double = gaps[k % gaps.size]

    /**
     * How many whole cycles to jump over to reach the cycle `since` falls in, for events beginning at `first`: the
     * walk then starts at `first + n * cycle` as the `n * size`th event, at least one whole cycle before `since`, so
     * the walk's own end is always in the cycles after it. Nothing is skipped, and the walk is the very one that
     * adds the gaps up from the first, until `since` is two cycles in. Beyond that the times differ from that walk's
     * by its own rounding only (a few ulps of the result, which grows with how many times it adds).
     */
    fun skippable(since: Double, first: Double): Int {
        val whole = floor((since - first) / cycle)
        return if (whole >= 2.0) minOf(whole - 1.0, MOST).toInt() else 0
    }

    private companion object {
        /** About two years of cycles: past that an event's count would overflow an Int. */
        const val MOST = 1_000_000.0
    }
}
