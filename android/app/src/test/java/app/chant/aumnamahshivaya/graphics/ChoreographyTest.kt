package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.Shared
import app.chant.aumnamahshivaya.TestTimelines
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.ui.session.ShivaLyrics
import app.chant.aumnamahshivaya.ui.session.aumLyric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The skies' choreography sampled at fixed moments and compared with shared/fixtures, as iOS's ChoreographyTests. */
class ChoreographyTest {
    @Test
    fun aumLyricsFadeWithinEachWordWithoutShowingDuringSilence() {
        val timeline = TestTimelines.aum
        val cycle = checkNotNull(timeline.cycle(0))
        assertNull(aumLyric(timeline, cycle.aum - 0.01))
        for ((start, word) in listOf(cycle.aum to "AUM", cycle.namah to "Namah", cycle.shivaya to "Shivaya")) {
            val cue = checkNotNull(aumLyric(timeline, start))
            assertEquals(word, cue.word.latin)
            assertEquals(0.0, cue.opacity(cue.start), 1e-9)
            assertEquals(1.0, cue.opacity((cue.start + cue.end) / 2), 1e-9)
            assertEquals(0.0, cue.opacity(cue.end), 1e-9)
        }
        assertNull(aumLyric(timeline, cycle.voiceEnd))
    }

    @Test
    fun shivaWindCarriesSnowThroughTheDrumPeakAndIntoTheNextPhrase() {
        val crest = ShivaWind.at(6.67, phraseIndex = 0)
        val settled = ShivaWind.at(11.5, phraseIndex = 0)
        val next = ShivaWind.at(-7.0, phraseIndex = 1)
        assertEquals(1.0, crest.push, 1e-9)
        assertEquals(0.0, settled.push, 1e-9)
        assertEquals(settled.swept, next.swept, 1e-9)
    }

    /** aum.json's timings. */
    private val timings = Shared.aum.timings

    @Test
    fun aumSession() {
        val timeline = Shared.timeline("chant-loop")
        val rows = Fixture.times(through = 2 * timeline.duration, step = STEP).map { t ->
            row(t, KindleLight(timings, timeline, t = t, level = LEVEL))
        }
        Fixture.check(
            Fixture(
                about = "KindleLight(chant-loop, t:, level: $LEVEL) every $STEP s over two loops of chant-loop.json",
                fields = KINDLE_FIELDS,
                rows = rows,
            ),
            "aum-choreography",
        )
    }

    /** Stillness, half dimmed: only the rim, glowing softly on each "Aum", and the words. */
    @Test
    fun aumStillness() {
        val timeline = Shared.timeline("chant-loop")
        val rows = Fixture.times(through = timeline.duration, step = STEP).map { t ->
            row(t, KindleLight(timings, timeline, t = t, level = LEVEL, quiet = 1.0, dim = 0.5))
        }
        Fixture.check(
            Fixture(
                about = "KindleLight(chant-loop, t:, level: $LEVEL, quiet: 1, dim: 0.5) every $STEP s over one loop " +
                    "of chant-loop.json",
                fields = KINDLE_FIELDS,
                rows = rows,
            ),
            "aum-stillness",
        )
    }

    /** The opening picture (visuals off from the start): the rim at rest and the words, nothing else of the chant. */
    @Test
    fun aumOpeningPicture() {
        val timeline = Shared.timeline("chant-loop")
        val chant = KindleLight(timings, timeline, t = 4.0, level = 0.0, quiet = 1.0)
        val opening = KindleLight(timings, timeline, t = 4.0, level = 0.0, quiet = 1.0, picture = KindleLight.Picture.OPENING)
        assertEquals(0.8, opening.quietRim, 0.0)
        assertEquals(chant.words, opening.words)
        assertTrue(opening.presence == 0.0 && opening.fall == -1.0 && opening.progress == 0.0)
        assertTrue("the chant's rim glows on its Aum", chant.quietRim > 0.8)
    }

    /** The quiet screens' rim alone is drawn 30 times a second; a drop and the session's light, 60. */
    @Test
    fun framesPerSecond() {
        assertEquals("before the first drop", 30, KindleLight.resting(timings, since = 2.0).framesPerSecond)
        assertEquals("a drop falling", 60, KindleLight.resting(timings, since = 3.6).framesPerSecond)
        assertEquals("its splash and the stone it woke", 60, KindleLight.resting(timings, since = 6.0).framesPerSecond)
        assertEquals("between drops", 30, KindleLight.resting(timings, since = 10.5).framesPerSecond)
        assertEquals("the closing screen", 30, KindleLight.resting(timings, since = 6.0, drops = false).framesPerSecond)
        val timeline = Shared.timeline("chant-loop")
        assertEquals("a session", 60, KindleLight(timings, timeline, t = 6.0, level = 0.6).framesPerSecond)
        assertEquals("stillness", 30, KindleLight(timings, timeline, t = 6.0, level = 0.0, quiet = 1.0).framesPerSecond)
    }

    /**
     * A quiet screen's drop plays out from its landing until the light it brought has left the stone (what a tap on
     * Aum's name waits for, ChantSwitch).
     */
    @Test
    fun restingDropPlaysOutUntilTheStoneHasFolded() {
        val landed = KindleLight.RESTING_RISE + timings.restingDropTime
        val done = landed + KindleLight.RESTING_FOLDED
        assertNull("before the first drop", KindleLight.restingDropPlayingOut(timings, since = 2.0))
        assertNull("falling", KindleLight.restingDropPlayingOut(timings, since = landed - 0.01))
        assertEquals("landed", done, KindleLight.restingDropPlayingOut(timings, since = landed)!!, 1e-9)
        assertEquals(done, KindleLight.restingDropPlayingOut(timings, since = done - 0.01)!!, 1e-9)
        assertTrue(KindleLight.resting(timings, since = done - 0.5).presence > 0)
        assertNull("played out", KindleLight.restingDropPlayingOut(timings, since = done))
        KindleLight.resting(timings, since = done).let {
            assertEquals("the stone back to the rim alone", 0.0, it.presence + it.entering + it.fed + it.charge, 0.0)
        }
    }

    /** Which frames are drawn at all (SkyView's FrameSkip): only those whose key differs, every one while it's null. */
    @Test
    fun frameKey() {
        val timeline = Shared.timeline("chant-loop")
        fun session(t: Double) = KindleLight(timings, timeline, t = t, level = LEVEL)
        fun still(t: Double) = KindleLight(timings, timeline, t = t, level = LEVEL, quiet = 1.0, dim = 0.5)
        assertNull("the session's light moving", session(6.0).frameKey)
        assertEquals("the darkness between recitations", emptyList<Float>(), session(18.5).frameKey)
        assertEquals("the same darkness a moment later", session(18.5).frameKey, session(19.0).frameKey)
        assertEquals("stillness, between Namah settling and Shivaya", still(8.0).frameKey, still(11.0).frameKey)
        assertNotEquals("stillness, Shivaya forming", still(11.0).frameKey, still(12.5).frameKey)
        // to the nearest 1/200, halves away from zero as Swift's rounded(): 0.0625 × 200 = 12.5 → 13
        val half = KindleLight(
            dropTop = 0.0, dropTime = 1.0, hang = 0.0, pull = 2.0, quiet = 1.0, quietRim = 0.0625, dim = 0.0,
            words = listOf(KindleLight.Word(0.0625f, 0f, 1f), KindleLight.Word(0f, 0f, 0f), KindleLight.Word(0f, 0f, 0f)),
        )
        assertEquals(listOf(13f, 0f, 200f, 0f, 0f, 0f, 0f, 0f, 0f, 13f, 0f), half.frameKey)
    }

    @Test
    fun heldWordsChangeOnlyOnAudioCues() {
        val timeline = Shared.timeline("chant-loop")
        val first = requireNotNull(timeline.cycle(index = 0))
        fun held(at: Double) = KindleLight.held(timings, timeline, at, dim = 0.0)
        val word = KindleLight.Word(1f, 0f, 1f)
        assertEquals(KindleLight.noWords, held(first.aum - 0.001).words)
        for ((index, span) in listOf(
            first.aum to first.namah, first.namah to first.shivaya, first.shivaya to first.voiceEnd,
        ).withIndex()) {
            val (start, end) = span
            val frame = held(start)
            assertEquals(listOf(index), frame.words.indices.filter { frame.words[it] == word })
            assertEquals(frame.frameKey, held(end - 0.001).frameKey)
            assertNotEquals(frame.frameKey, held(end).frameKey)
            assertEquals(0.8, frame.quietRim, 0.0)
            assertEquals(-1.0, frame.fall, 0.0)
        }
        assertEquals(KindleLight.noWords, held(first.voiceEnd).words)
        assertEquals(held(first.aum).frameKey, held(timeline.duration + first.aum + 0.01).frameKey)
    }

    @Test
    fun aumResting() {
        val rows = Fixture.times(through = 90.0, step = STEP).map { t -> row(t, KindleLight.resting(timings, since = t)) }
        Fixture.check(
            Fixture(
                about = "KindleLight.resting(since:) every $STEP s for 90 s: the quiet screens' rim and their uneven drops",
                fields = KINDLE_FIELDS,
                rows = rows,
            ),
            "aum-resting",
        )
    }

    @Test
    fun aumTuningIsAumJson() {
        val tuning = Shared.aum
        assertEquals(listOf(1024.0, 1536.0), tuning.canvas)
        assertEquals(listOf(512.0, 740.0), tuning.heart)
        assertEquals(listOf(512.0, 812.0), tuning.base)
        assertEquals(listOf(512.0, 676.0), tuning.dropImpact)
        assertEquals(0.58, tuning.timings.fallTime, 0.0)
        assertEquals(2.1, tuning.timings.darkBefore, 0.0)
        assertEquals(270.0, tuning.timings.sessionDropTop, 0.0)
        assertEquals(0.35, tuning.timings.turning, 0.0)
        val malformed = Shared.text("chant-assets/aum.json").replace("\"canvas\": [1024, 1536]", "\"canvas\": [1024]")
        assertNull("a place not two numbers", AumTuning.parse(malformed))
        assertNull("no timings", AumTuning.parse("""{"canvas": [1, 2], "heart": [1, 2], "base": [1, 2]}"""))
        assertNull("not JSON", AumTuning.parse("{"))
    }

    /** Shiva's sung word: gathering to its peak late in the vowel, its print then its glow receding, rising throughout. */
    @Test
    fun shivaLyricsLight() {
        val cue = ChantTimeline.Span(10.0, 12.0)
        val peak = 10.0 + 0.62 * 2.0
        val start = ShivaLyrics.light(at = 10.0, cue = cue)
        assertEquals(ShivaLyrics.Level(ink = 0.0, glow = 0.0, offset = 31.0, maskEdge = 69.0), start)
        val top = ShivaLyrics.light(at = peak, cue = cue)
        assertEquals(1.0, top.ink, 1e-12)
        assertEquals(1.0, top.glow, 1e-12)
        assertEquals(31 - 9.5 * 1.24, top.offset, 1e-12)
        assertEquals(118.0, top.maskEdge, 1e-12)
        val printGone = ShivaLyrics.light(at = 12.92, cue = cue)
        assertEquals("the print gone 0.92 s after the vowel", 0.0, printGone.ink, 1e-12)
        assertTrue("its glow still there", printGone.glow > 0)
        val echoed = ShivaLyrics.light(at = 12.0 + ShivaLyrics.echoTime, cue = cue)
        assertEquals("the glow gone with the echo", 0.0, echoed.glow, 1e-12)
        assertEquals("and it rises no further", echoed.offset, ShivaLyrics.light(at = 20.0, cue = cue).offset, 1e-12)
    }

    // TODO: [tests] ShivaLyrics.light is still copied by hand from ShivaLyrics.swift, with nothing keeping the two
    //  equal (shivaLyricsLight above checks its shape on Android alone). Have iOS's ChoreographyTests record
    //  "shiva-lyrics" (light at each STEP over shiva-loop's shivaVoiceCues, through each word's echo) and check it here
    //  with Fixture.check, as kailash() does.

    @Test
    fun kailash() {
        val timeline = Shared.timeline("shiva-loop")
        val choreography = KailashChoreography(timeline, Shared.kailash)
        val rows = Fixture.times(through = 2 * timeline.duration, step = STEP).map { t ->
            val l = choreography.light(at = t, stormAmount = 1.0)
            val s = l.storm
            listOf(
                t, l.aware, l.shiva, l.gust, s?.time ?: -1.0, s?.atlasTime ?: -1.0, (s?.phraseIndex ?: -1).toDouble(),
                s?.amount ?: 0.0,
            )
        }
        Fixture.check(
            Fixture(
                about = "KailashChoreography(shiva-loop, kailash.json).light(at:, stormAmount: 1) every $STEP s over " +
                    "two loops of shiva-loop.json; storm fields -1 when there is none",
                fields = listOf(
                    "t", "aware", "shiva", "gust", "stormTime", "stormAtlasTime", "stormPhraseIndex", "stormAmount",
                ),
                rows = rows,
            ),
            "kailash-choreography",
        )
    }

    @Test
    fun kailashTuningIsKailashJson() {
        val tuning = Shared.kailash
        assertEquals(listOf(0.18, 0.26, 0.33, 0.40, 0.49, 1.0), tuning.awareness.reach)
        assertEquals(1.2, tuning.awareness.delay, 0.0)
        assertEquals(560 / 30.0, tuning.storm.length, 1e-12)
        assertEquals(7.0, tuning.storm.leadIn, 0.0)
        assertEquals(listOf(1024.0, 1536.0), tuning.canvas)
        assertEquals(listOf(509.0, 554.0), tuning.summit)
        assertEquals(6912 to 7680, tuning.storm.atlasSize)
        assertEquals(4608 to 2592, tuning.storm.chromaSize)
        assertNull("no awareness steps", KailashTuning.parse("""{"awareness": {"reach": []}, "storm": {}}"""))
        assertNull("not JSON", KailashTuning.parse("{"))
    }

    @Test
    fun kailashAwarenessDoesNotRestartWithTheStorm() {
        val cues = KailashChoreography(TestTimelines.shiva, Shared.kailash)
        assertEquals(0.0, cues.light(at = 0.0).aware, 1e-8)
        assertEquals(1.0, cues.light(at = 15.0).aware, 1e-8)
        assertEquals(1.0, cues.light(at = 20.0).aware, 1e-8)
        val first = requireNotNull(cues.light(at = 3.0, stormAmount = 1.0).storm)
        val next = requireNotNull(cues.light(at = 23.0, stormAmount = 1.0).storm)
        assertEquals(first.phraseIndex + 1, next.phraseIndex)
        assertEquals(first.atlasTime, next.atlasTime, 1e-8)
    }

    private companion object {
        const val STEP = 0.25

        /** The voice level the Aum samples are given: steady, so the fixture doesn't depend on the recording's sound. */
        const val LEVEL = 0.6

        val KINDLE_FIELDS = listOf(
            "t", "progress", "gain", "presence", "fall", "charge", "fed", "glowing", "cosmos", "seed", "resting",
            "dropTop", "quiet", "quietRim", "dim", "dropTime", "hang", "pull", "energy", "voice", "clock", "entering",
            "aumFormed", "aumGone", "aumDevanagari", "namahFormed", "namahGone", "namahDevanagari",
            "shivayaFormed", "shivayaGone", "shivayaDevanagari",
        )

        fun row(t: Double, l: KindleLight): List<Double> = listOf(
            t, l.progress, l.gain, l.presence, l.fall, l.charge, l.fed, l.glowing, l.cosmos, l.seed, l.resting,
            l.dropTop, l.quiet, l.quietRim, l.dim, l.dropTime, l.hang, l.pull, l.energy, l.voice, l.clock, l.entering,
        ) + l.words.flatMap { listOf(it.formed.toDouble(), it.gone.toDouble(), it.devanagari.toDouble()) }
    }
}
