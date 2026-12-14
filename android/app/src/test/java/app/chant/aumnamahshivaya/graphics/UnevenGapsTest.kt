package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.testing.Shared
import java.math.BigDecimal
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quiet screens' drops and Shiva's gusts, found by jumping over whole cycles of their gaps (UnevenGaps), against
 * the walk that added the gaps up from the first one (kept here as it was), and against the sums done exactly.
 */
class UnevenGapsTest {
    private class Found(val last: Double?, val index: Int, val next: Double)

    /** The walk as KindleLight.restingDrops and ShivaGusts.around did it: from the first, every gap in turn. */
    private fun walked(first: Double, gaps: List<Double>, since: Double): Found {
        var setOff = first
        var k = 0
        var last: Double? = null
        var index = 0
        while (setOff <= since) {
            last = setOff
            index = k
            setOff += gaps[k % gaps.size]
            k += 1
        }
        return Found(last, index, setOff)
    }

    /** The same with every time the exact sum of the decimals written in the gaps. */
    private fun exact(first: Double, gaps: List<Double>, since: Double): Found {
        val decimals = gaps.map { BigDecimal(it.toString()) }
        val start = BigDecimal(first.toString())
        val cycle = decimals.reduce(BigDecimal::add)
        val whole = BigDecimal(since.toString()).subtract(start).divide(cycle, 0, java.math.RoundingMode.FLOOR)
        // a cycle or two before `since` is as good a place to begin as the first (the same events follow)
        val skipped = (whole.toInt() - 2).coerceAtLeast(0)
        var setOff = start + cycle * BigDecimal(skipped)
        var k = skipped * gaps.size
        var last: BigDecimal? = null
        var index = 0
        while (setOff <= BigDecimal(since.toString())) {
            last = setOff
            index = k
            setOff += decimals[k % gaps.size]
            k += 1
        }
        return Found(last?.toDouble(), index, setOff.toDouble())
    }

    private val restingGaps = listOf(8.4, 10.8, 7.6, 12.2, 9.1, 11.4, 7.9, 10.1)
    private val gustGaps = listOf(12.6, 15.8, 11.4, 17.2, 13.7, 16.3, 11.9, 14.8)
    private val restingRise = Shared.aum.timings.restingRise

    private fun resting(since: Double): Found =
        KindleLight.restingDrops(Shared.aum.timings, since).let { Found(it.last, it.index, it.next!!) }

    private fun gusts(since: Double): Found =
        ShivaGusts.around(since).let { Found(it.last, -1, it.next) }

    private fun assertSame(expected: Found, actual: Found, tolerance: Double, what: String, checkIndex: Boolean = true) {
        assertEquals("$what: whether one has set off", expected.last == null, actual.last == null)
        if (expected.last != null) assertEquals("$what: the latest", expected.last!!, actual.last!!, tolerance)
        if (checkIndex) assertEquals("$what: which it was", expected.index, actual.index)
        assertEquals("$what: the next", expected.next, actual.next, tolerance)
    }

    /** Within two cycles of the first nothing is jumped over: the very walk, to the last bit. */
    @Test
    fun theFirstTwoCyclesAreTheWalkItself() {
        val resting = restingGaps.sum()
        val gust = gustGaps.sum()
        for (since in listOf(0.0, 1.0, restingRise, restingRise + 0.001, 40.0, 100.0, restingRise + 2 * resting - 0.01)) {
            assertSame(walked(restingRise, restingGaps, since), resting(since), 0.0, "resting at $since")
        }
        for (since in listOf(0.0, 3.9, 4.0, 20.0, 130.0, 4.0 + 2 * gust - 0.01)) {
            val found = walked(4.0, gustGaps, since)
            assertSame(found, gusts(since), 0.0, "gusts at $since", checkIndex = false)
        }
    }

    /** A screen that has sat still for hours finds the same drops and gusts, to the rounding of the sums. */
    @Test
    fun longStillnessFindsWhatTheWalkDid() {
        for (since in listOf(10_000.0, 123_456.789, 1e6)) {
            val oldResting = walked(restingRise, restingGaps, since)
            val newResting = resting(since)
            // the walk's own sums have drifted by up to ~1e-6 s of their exact values by then; the jump's haven't
            assertSame(oldResting, newResting, 1e-6, "resting at $since")
            assertSame(exact(restingRise, restingGaps, since), newResting, 1e-9, "resting at $since, exactly")

            val oldGusts = walked(4.0, gustGaps, since)
            val newGusts = gusts(since)
            assertSame(oldGusts, newGusts, 1e-6, "gusts at $since", checkIndex = false)
            assertSame(exact(4.0, gustGaps, since), newGusts, 1e-9, "gusts at $since, exactly", checkIndex = false)
        }
    }

    /** Across the jump's own threshold and at random moments, the same drops and gusts are found. */
    @Test
    fun noMomentFindsAnotherDrop() {
        val random = Random(20240611)
        val sinces = List(2000) { random.nextDouble() * 2e6 } +
            List(400) { restingRise + 100.0 + it * 0.37 } +                 // the first jump, in steps
            List(400) { 4.0 + 200.0 + it * 0.77 }
        for (since in sinces) {
            assertSame(walked(restingRise, restingGaps, since), resting(since), 1e-6, "resting at $since")
            assertSame(walked(4.0, gustGaps, since), gusts(since), 1e-6, "gusts at $since", checkIndex = false)
        }
    }

    @Test
    fun theJumpIsFastNoMatterHowLongTheScreenHasSat() {
        // not a timing test: only that a moment far out is answered at once and has a drop before it
        val far = resting(5e7)
        assertTrue(far.last!! <= 5e7 && far.next > 5e7)
        assertNull(gusts(0.0).last)
        assertEquals(4.0, gusts(0.0).next, 0.0)
    }

    @Test
    fun anUnreadableMomentFindsNothingYet() {
        val nan = KindleLight.restingDrops(Shared.aum.timings, Double.NaN)
        assertNull(nan.last)
        assertEquals(restingRise, nan.next!!, 0.0)
        assertNull(ShivaGusts.around(Double.NaN).last)
    }
}
