package app.chant.aumnamahshivaya.chant

import app.chant.aumnamahshivaya.testing.Shared
import app.chant.aumnamahshivaya.testing.TestTimelines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

/** As iOS's ChantTimelineTests, against the same shared files. */
class ChantTimelineTest {
    private val aum = Shared.timeline("chant-loop")
    private val shiva = Shared.timeline("shiva-loop")

    @Test
    fun aumCycles() {
        val first = requireNotNull(aum.cycle(index = 0))
        assertEquals(2.841021, first.aum, 0.0)
        assertEquals(12.401021, first.voiceEnd, 0.0)
        assertNull(aum.cycle(index = -1))
        assertNull("nothing before the first Aum", aum.cycle(at = 1.0))
        assertEquals(first.aum, aum.cycle(at = first.aum)?.aum ?: Double.NaN, 0.0)
    }

    @Test
    fun loopRepeatsShiftCues() {
        val n = aum.started(at = aum.duration - 1e-6)
        assertEquals("recitations in one pass", 8, n)
        val first = requireNotNull(aum.cycle(index = 0))
        val again = requireNotNull(aum.cycle(index = n))
        assertEquals(first.aum + aum.duration, again.aum, 1e-9)
        assertEquals(first.shivaya + aum.duration, again.shivaya, 1e-9)
        assertEquals(aum.end(of = 2) + aum.duration, aum.end(of = n + 2), 1e-9)
        var t = 0.0
        while (t < aum.duration) {
            assertEquals(aum.started(at = t) + n, aum.started(at = t + aum.duration))
            assertEquals(aum.completed(at = t) + 2 * n, aum.completed(at = t + 2 * aum.duration))
            t += 1.7
        }
    }

    @Test
    fun position() {
        assertEquals(0, aum.started(at = 0.0))
        assertEquals(1, aum.started(at = 2.841021))
        assertEquals(0, aum.completed(at = 12.40102))
        assertEquals(1, aum.completed(at = 12.401021))
        assertEquals(0, aum.started(at = -5.0))
    }

    @Test
    fun sessionLength() {
        assertEquals(1, aum.clamp(0))
        assertEquals("a looping recording has no upper limit", 5000, aum.clamp(5000))
        for (n in listOf(1, 3, 8, 9, 108)) {
            assertEquals(aum.end(of = n - 1) + 5, aum.duration(count = n), 1e-9)
            assertEquals(n, aum.count(forSeconds = aum.duration(count = n)))
            assertEquals(max(n - 1, 1), aum.count(forSeconds = aum.duration(count = n) - 0.01))
        }
        assertEquals("at least one", 1, aum.count(forSeconds = 0.0))
    }

    @Test
    fun shivaRoundsAndWords() {
        assertEquals("rounds in one pass", 10, shiva.started(at = shiva.duration - 1e-6))
        assertTrue(shiva.hasShivaPhrases)
        assertNull("Shiva Shiva has rounds, not Aum's cycles", shiva.cycle(index = 0))
        assertEquals(ChantTimeline.Span(9.14, 11.74), shiva.shivaWord(at = 10.0))
        assertNull("between the words", shiva.shivaWord(at = 12.5))
        assertEquals(ChantTimeline.Span(9.14, 11.74), shiva.shivaWord(at = 12.5, release = 1.0))
        val later = requireNotNull(shiva.shivaWord(at = 10 + shiva.duration))
        assertEquals(9.14 + shiva.duration, later.start, 1e-9)

        assertEquals(ChantTimeline.Phrase(0, 9.14, 27.806), shiva.shivaPhrase(at = 10.0))
        assertNull("before the first phrase", shiva.shivaPhrase(at = 5.0))
        val wrapped = requireNotNull(shiva.shivaPhrase(at = shiva.duration + 10))
        assertEquals(10, wrapped.index)
        assertEquals(9.14 + shiva.duration, wrapped.start, 1e-9)
    }

    /** The rounds counted across the loop's seam. */
    @Test
    fun cuesWrapAndCountContinuesAcrossTheSeam() {
        val aum = TestTimelines.aum
        assertEquals(2, aum.started(at = 32.25))
        assertEquals(2, aum.started(at = 34.0))
        assertEquals(3, aum.started(at = 34.25))
        assertEquals(44.25, aum.end(of = 2), 1e-8)
        assertEquals(33.0, aum.duration(count = 2), 1e-8)
        assertEquals(3, aum.count(forSeconds = 60.0))
        assertEquals(2, TestTimelines.shiva.started(at = 20.0))
    }

    @Test
    fun rejectsMalformedFiles() {
        fun parse(json: String) = ChantTimeline.parse(json)
        assertNotNull(parse("""{"duration": 10, "repeats": true, "cycles": [[1, 2, 3, 4]]}"""))
        assertNull("doesn't loop", parse("""{"duration": 10, "cycles": [[1, 2, 3, 4]]}"""))
        assertNull("doesn't loop", parse("""{"duration": 10, "repeats": false, "cycles": [[1, 2, 3, 4]]}"""))
        assertNull("no length", parse("""{"duration": 0, "repeats": true, "cycles": [[1, 2, 3, 4]]}"""))
        assertNull("no recitations", parse("""{"duration": 10, "repeats": true, "cycles": []}"""))
        assertNull("a short row", parse("""{"duration": 10, "repeats": true, "cycles": [[1, 2, 3]]}"""))
        assertNull("out of order", parse("""{"duration": 10, "repeats": true, "cycles": [[5, 6, 7, 8], [1, 2, 3, 4]]}"""))
        assertNull("ends before it begins", parse("""{"duration": 10, "repeats": true, "cycles": [[5, 6, 7, 4]]}"""))
        assertNull("beyond the recording", parse("""{"duration": 10, "repeats": true, "cycles": [[1, 2, 3, 11]]}"""))
        assertNotNull(parse("""{"duration": 10, "repeats": true, "rounds": [[0, 5], [5, 10]]}"""))
        assertNull("neither cycles nor rounds", parse("""{"duration": 10, "repeats": true}"""))
        assertNull("no cue rate", parse("""{"duration": 10, "repeats": true, "rounds": [[0, 5]], "swell": {"rate": 0}}"""))
        assertNull("not JSON", parse("""{"duration": 10,"""))
    }
}
