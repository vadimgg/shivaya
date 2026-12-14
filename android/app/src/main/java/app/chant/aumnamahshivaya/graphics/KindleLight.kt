package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.ChantTimeline
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow

/**
 * The sky at one moment of the chant: a pure function of the chant clock and the voice level, which the renderer hands
 * to the shader (as iOS's KindleLight, which KindleRenderer hands to Kindle.metal).
 * Each recitation begins in absolute darkness. A drop of light falls down the beam, leaving a trail that fades fast,
 * and strikes the linga exactly as "Aum" sounds; the linga glows into sight and its aura grows as it takes the light in.
 * The universe expands out of it, gathering pace through "Namah", its acceleration greatest as "Shivaya" sounds, and is
 * at its fullest as the voice ends; then it collapses, quickly at first, slowing down slowly into darkness again.
 *
 * The timings come from shared/chant-assets/aum.json (AumTuning), which the iOS app and the offline preview read too,
 * and are passed in. The curves' own coefficients stay in code: the choreography fixtures (shared/fixtures) keep the two
 * apps' curves equal.
 */
internal data class KindleLight(
    /** How far the overflow has spread: 0 … 1.2 (Kindle.metal's stages). */
    val progress: Double = 0.0,
    /** Dims a little as it folds. */
    val gain: Double = 1.0,
    /** The linga itself: dark until the drop of light strikes it, dark again once folded. */
    val presence: Double = 0.0,
    /** Seconds since the drop of light set off down the beam (it strikes at dropTime); -1 none. */
    val fall: Double = -1.0,
    /** How charged the aura is. */
    val charge: Double = 0.0,
    /** How much of the drop's light the stone has taken in: 0 as it strikes … 1. */
    val fed: Double = 0.0,
    /** Frame 4's glow about the stone, spread out through "Namah": 0 … 1. */
    val glowing: Double = 0.0,
    /** The universe to the fore while "Shivaya" is held: 0 … 1. */
    val cosmos: Double = 0.0,
    /** Which recitation's drop it is: its splash scatters differently each time. */
    val seed: Double = 0.0,
    /** The quiet screens' golden rim in the darkness: 0 … 1. */
    val resting: Double = 0.0,
    /** Where the drop gathers and lets go (image y). */
    val dropTop: Double,
    /** Stillness: 0 the full painting … 1 only the golden rim (and the words), to spare power. */
    val quiet: Double = 0.0,
    /** The rim's light in stillness, glowing softly on each "Aum". */
    val quietRim: Double = 0.0,
    /** The listener's dimming in stillness: 0 … 1, nearly black. */
    val dim: Double = 0.0,
    /** How long this drop takes, from gathering to landing. */
    val dropTime: Double,
    /** How long it hangs as it gathers before it lets go (s). */
    val hang: Double,
    /** How it gathers speed: its place down the beam ∝ time^pull. */
    val pull: Double,
    /** The aura's own clock, running faster as "Namah" accelerates and "Shivaya" peaks. */
    val energy: Double = 0.0,
    val voice: Double = 0.0,
    val clock: Double = 0.0,
    /** AUM, Namah, Shivaya. */
    val words: List<Word> = noWords,
    /** 1 from the drop's strike while it builds up, 0 as it folds. */
    val entering: Double = 0.0,
) {
    /** A word's states: formed, gone, and its Devanagari formed. */
    data class Word(val formed: Float, val gone: Float, val devanagari: Float)

    // The session

    /**
     * What the session's picture follows: the chant, or nothing yet (its opening image: the rim at rest and the words,
     * while the visuals have been off from the start).
     */
    enum class Picture { OPENING, CHANT }

    /** A drop's place: seconds since it set off, and its splash's seed. */
    private data class Drop(val fall: Double, val seed: Double)

    // The quiet screens

    /** One of the quiet screens' drops: when it sets off (seconds into the screen), and which it is (its splash's seed). */
    data class RestingDrop(val setOff: Double, val index: Int)

    /**
     * The quiet screens' drops at a moment: when the latest set off (null before the first), which it was, and when the
     * next will.
     */
    data class RestingDrops(val last: Double?, val index: Int, val next: Double?)

    // Drawing only what changes

    /** Full stillness: only the rim and the words are drawn, at most 30 times a second. */
    val isStill: Boolean get() = quiet >= 0.999

    /**
     * The quiet screens between drops: the golden rim alone, streaming slowly (a cycle in 3.5 s, Kindle.metal), with
     * no drop falling or splashing and the stone not woken.
     */
    val isRimAlone: Boolean
        get() = resting > 0 && quiet == 0.0 && fall < 0 && presence == 0.0 && entering == 0.0 && fed == 0.0 &&
            charge == 0.0

    /**
     * How often its frame needs drawing: 30 times a second while it changes slowly (stillness, the rim alone), 60
     * while a drop falls and the light moves.
     */
    val framesPerSecond: Int get() = if (isStill || isRimAlone) 30 else 60

    /**
     * What a frame shows, while a few numbers can tell it: the sky draws a frame only when this differs from the last
     * one drawn (that frame stays on screen meanwhile), and every frame while it is null. In full stillness, the
     * words' states, the rim's light and the dimming; in the darkness between recitations with no word showing,
     * nothing at all.
     */
    val frameKey: FrameKey?
        get() {
            if (isStill) {
                // to the nearest, halves away from zero as Swift's rounded() (the values are never negative)
                fun q(x: Float) = floor(x * 200 + 0.5f)
                val aum = words[0]
                val namah = words[1]
                val shivaya = words[2]
                return FrameKey.Still(
                    q(aum.formed), q(aum.gone), q(aum.devanagari),
                    q(namah.formed), q(namah.gone), q(namah.devanagari),
                    q(shivaya.formed), q(shivaya.gone), q(shivaya.devanagari),
                    q(quietRim.toFloat()), q(dim.toFloat()),
                )
            }
            return if (isDark) FrameKey.Dark else null
        }

    /**
     * What `frameKey` is: compared by value, and made of numbers alone, so a still sky's frames cost one small object
     * each and the dark one's none (a list of lists of boxed floats, before).
     */
    sealed interface FrameKey {
        /** Nothing lit and no word showing: the same frame whatever the other values are. */
        data object Dark : FrameKey

        /** Each of the three words' formed, gone and Devanagari states, then the rim's light and the dimming, in 1/200s. */
        data class Still(
            val aumFormed: Float, val aumGone: Float, val aumDevanagari: Float,
            val namahFormed: Float, val namahGone: Float, val namahDevanagari: Float,
            val shivayaFormed: Float, val shivayaGone: Float, val shivayaDevanagari: Float,
            val rim: Float, val dim: Float,
        ) : FrameKey
    }

    /** Nothing lit, no drop and no word showing: Kindle.metal then draws only black, whatever the other values are. */
    private val isDark: Boolean
        get() = presence == 0.0 && resting == 0.0 && fall < 0 && quiet <= 0.001 &&
            words.all { it.formed < 0.001f || it.gone > 0.999f }

    companion object {
        /** Three words, none formed yet. */
        val noWords = List(3) { Word(0f, 0f, 0f) }
        private val heldWords = noWords.indices.map { active ->
            noWords.mapIndexed { index, empty -> if (index == active) Word(1f, 0f, 1f) else empty }
        }

        /** A fixed rim and the current word, held until the next audio cue. */
        fun held(timings: AumTuning.Timings, timeline: ChantTimeline, at: Double, dim: Double): KindleLight {
            val cycle = timeline.cycle(at)
            val words = when {
                cycle == null || at >= cycle.voiceEnd -> noWords
                at < cycle.namah -> heldWords[0]
                at < cycle.shivaya -> heldWords[1]
                else -> heldWords[2]
            }
            return KindleLight(
                dropTop = timings.sessionDropTop, quiet = 1.0, quietRim = 0.8, dim = dim,
                dropTime = timings.fallTime, hang = timings.hang, pull = timings.pull, words = words,
            )
        }

        // The session

        /**
         * The session's light at `t` seconds into the recording, with the voice at `level` (0…1), `quiet` still (0 the
         * full visuals) and `dim` dimmed: `KindleLight(timings, timeline, t = …, level = …)`, as iOS's init.
         *
         * Each part follows its own recitation, looking ahead by its own lead: the words from 0.3 s before the next
         * "Aum" (each gathers as it is sung), the drop from when it sets off (`fallTime` before), the picture's own
         * clocks from a little before that (in the darkness), and its light from the recitation sounding now.
         */
        operator fun invoke(
            timings: AumTuning.Timings,
            timeline: ChantTimeline,
            t: Double,
            level: Double,
            quiet: Double = 0.0,
            dim: Double = 0.0,
            picture: Picture = Picture.CHANT,
            showWords: Boolean = true,
        ): KindleLight {
            /** The recitation begun `lead` seconds from now (−1 before the first). */
            fun recitation(ahead: Double): Int = timeline.started(at = t + ahead) - 1
            val words = if (showWords) timeline.cycle(index = recitation(ahead = 0.3))?.let { words(it, t) } ?: noWords
                else noWords
            if (picture != Picture.CHANT) {
                return KindleLight(
                    dropTop = timings.sessionDropTop, quiet = quiet, quietRim = 0.8, dim = dim,
                    dropTime = timings.fallTime, hang = timings.hang, pull = timings.pull, clock = t, words = words,
                )
            }
            val sounding = timeline.cycle(at = t)
            val quietRim = if (quiet > 0 && sounding != null) {
                // in stillness the rim glows softly as each "Aum" sounds, and settles, done within 3 s (so the screen
                // can rest unchanged, undrawn, until the next)
                val c = sounding
                val glow = smoothstep(c.aum - 0.15, c.aum + 0.35, t) * (1 - smoothstep(c.aum + 0.35, c.aum + 3.0, t))
                quiet * (0.8 + 0.7 * glow)
            } else {
                0.8 * quiet
            }
            val voice = level.coerceIn(0.0, 1.0).pow(1.3)
            val soundingRecitation = recitation(ahead = 0.0)
            // the recitation whose own clocks run now: the next one takes over in the darkness just before its drop
            // sets off (not at its "Aum", where the drop strikes into a lit stone), so they never jump in sight
            val clockRecitation = recitation(ahead = timings.fallTime + 0.4)
            var folding = 0.0
            var shown = 0.0
            var presence = 0.0
            var entering = 0.0
            var charge = 0.0
            var fed = 0.0
            var glowing = 0.0
            var cosmos = 0.0
            var energy = 0.0
            for (i in listOf(soundingRecitation, soundingRecitation + 1)) {
                val c = timeline.cycle(index = i) ?: continue
                val folded = folded(timings, timeline, i)
                shown = maxOf(shown, seen(timings, c, t, folded))
                presence = maxOf(presence, lit(c, t) * faded(t, folded))
                entering = maxOf(entering, entered(c, t) * (1 - smoothstep(c.voiceEnd - 0.2, c.voiceEnd + 1.2, t)))
                charge = maxOf(charge, charge(c, t))
                fed = maxOf(fed, intake(c, t) * faded(t, folded))
                glowing = maxOf(glowing, glowing(timings, c, t, folded))
                cosmos = maxOf(cosmos, cosmos(c, t))
                if (i == clockRecitation) {
                    folding = fold(timings, c, t, folded)
                    energy = energy(c, t)
                }
            }
            // the drop of light on its way down, or its trail fading after the strike
            val dropRecitation = recitation(ahead = timings.fallTime)
            val drop = timeline.cycle(index = dropRecitation)?.let {
                drop(setOff = it.aum - timings.fallTime, index = dropRecitation, t = t, dropTime = timings.fallTime)
            }
            return KindleLight(
                progress = spread(seen = shown),
                gain = 1 - 0.25 * folding,
                presence = presence,
                fall = drop?.fall ?: -1.0,
                charge = charge,
                fed = fed,
                glowing = glowing,
                cosmos = cosmos,
                seed = drop?.seed ?: 0.0,
                dropTop = timings.sessionDropTop,
                quiet = quiet,
                quietRim = quietRim,
                dim = dim,
                dropTime = timings.fallTime,
                hang = timings.hang,
                pull = timings.pull,
                energy = energy,
                voice = voice,
                clock = t,
                words = words,
                entering = entering,
            )
        }

        /**
         * The drop that set off at `setOff` (the `index`th), taking `dropTime`: falling, then its trail and splash
         * fading for a few seconds; null once gone.
         */
        private fun drop(setOff: Double, index: Int, t: Double, dropTime: Double): Drop? {
            val since = t - setOff
            return if (since < dropTime + 6) Drop(fall = since, seed = (index % 251).toDouble()) else null
        }

        // The quiet screens

        /** The quiet screens' drop on its way at `since`, if one is: gathering under the title, or falling until it lands. */
        fun restingDropOnItsWay(timings: AumTuning.Timings, since: Double): RestingDrop? {
            val drops = restingDrops(timings, since)
            val last = drops.last
            if (last != null && since < last + timings.restingDropTime) {
                return RestingDrop(setOff = last, index = drops.index)
            }
            val next = drops.next
            if (next != null && since >= next - timings.restingGather) {
                return RestingDrop(setOff = next, index = if (last == null) 0 else drops.index + 1)
            }
            return null
        }

        /**
         * When the quiet screens' last drop will have played out, while it is playing out at `since`: landed, the light
         * it brought still in the stone, not yet folded back down to the rim (RESTING_FOLDED after it landed); null
         * otherwise.
         */
        fun restingDropPlayingOut(timings: AumTuning.Timings, since: Double): Double? {
            val last = restingDrops(timings, since).last ?: return null
            val landed = last + timings.restingDropTime
            val done = landed + RESTING_FOLDED
            return if (since >= landed && since < done) done else null
        }

        /** The gaps between the quiet screens' drops: uneven (never a beat), repeating. */
        private val restingGaps = UnevenGaps(doubleArrayOf(8.4, 10.8, 7.6, 12.2, 9.1, 11.4, 7.9, 10.1))

        /**
         * The quiet screens' drops, at uneven intervals (never a beat): when the latest set off (null before the first)
         * and which it was, and when the next will. With `only`, that drop alone (the one carrying a change of chant).
         * Whole cycles of gaps are jumped over (UnevenGaps), so it costs the same however long the screen has sat there.
         */
        fun restingDrops(timings: AumTuning.Timings, since: Double, only: RestingDrop? = null): RestingDrops {
            if (only != null) {
                return if (since < only.setOff) {
                    RestingDrops(null, only.index, only.setOff)
                } else {
                    RestingDrops(only.setOff, only.index, null)
                }
            }
            val first = timings.restingRise                                 // the first, as the rim has fully risen
            val skipped = restingGaps.skippable(since, first)
            var setOff = first + skipped * restingGaps.cycle
            var k = skipped * restingGaps.size
            var last = Double.NaN                                           // unboxed: none yet
            var index = 0
            while (setOff <= since) {
                last = setOff
                index = k
                setOff += restingGaps[k]
                k += 1
            }
            return RestingDrops(if (last.isNaN()) null else last, index, setOff)
        }

        /** How long after a quiet screen's drop lands the stone has folded back down to the rim alone (s). */
        const val RESTING_FOLDED = 4.6

        /**
         * The quiet screens (the start and the end): in the darkness only the linga's golden rim (the user's "Golden
         * Rim in Darkness", fitted onto the session's stone: tools/rest.py), coming out of darkness as the screen
         * appears (`since`, seconds, over `timings.restingRise`). With `drops`, now and then, unevenly, the session's own "Aum" plays, unchanged:
         * its drop of light falls and lands, splatters, the stone wakes from where it entered and its aura takes the
         * drop's light in; then, as at a recitation's end, it folds back down to the rim before the next drop. With
         * `only`, that drop alone.
         */
        fun resting(
            timings: AumTuning.Timings,
            since: Double,
            drops: Boolean = true,
            dropTop: Double = timings.sessionDropTop,
            only: RestingDrop? = null,
        ): KindleLight {
            val dropTime = timings.restingDropTime
            val shown = smoothstep(0.0, timings.restingRise, since)
            var drop: Drop? = null
            var presence = 0.0
            var entering = 0.0
            var fed = 0.0
            var charge = 0.0
            val setOff = if (drops) restingDrops(timings, since, only) else null
            val last = setOff?.last
            if (setOff != null && last != null) {
                val a = last + dropTime                                          // where it lands: its "Aum"
                val c = ChantTimeline.Cycle(aum = a, namah = a + 2.2, shivaya = a + 3.7, voiceEnd = a + 9.5)
                val fade = faded(since, folded = a + RESTING_FOLDED)            // back down to the rim
                drop = drop(setOff = last, index = setOff.index, t = since, dropTime = dropTime)
                presence = lit(c, since) * fade
                entering = entered(c, since) * fade
                fed = intake(c, since) * fade
                charge = 0.35 * intake(c, since) * fade                         // "Aum"'s own charge: the drop taken in
            }
            return KindleLight(
                presence = presence,
                fall = drop?.fall ?: -1.0,
                charge = charge,
                fed = fed,
                seed = drop?.seed ?: 0.0,
                resting = shown * (1 - 0.8 * presence),                         // the woken stone's own rim takes over
                dropTop = dropTop,
                dropTime = dropTime,
                hang = 0.0,
                pull = timings.restingPull,
                energy = since,                       // one steady clock: the rim's light never jumps between drops
                clock = since,
                entering = entering,
            )
        }

        // One recitation

        /**
         * When recitation `i` has folded back into darkness: slowly through the exhale, leaving a moment of absolute
         * darkness before the next drop of light sets off.
         */
        fun folded(timings: AumTuning.Timings, timeline: ChantTimeline, i: Int): Double {
            val c = timeline.cycle(index = i) ?: return 0.0
            val next = timeline.cycle(index = i + 1) ?: return c.voiceEnd + 5.8
            return minOf(c.voiceEnd + 5.8, next.aum - timings.darkBefore)
        }

        /** The stone coming to light as the drop strikes it, the moment "Aum" sounds. */
        fun lit(c: ChantTimeline.Cycle, t: Double): Double = smoothstep(c.aum - 0.25, c.aum + 0.6, t)

        /** What is left of the stone's light as it folds back into darkness by `folded`: 1 … 0 over its last 1.8 s. */
        fun faded(t: Double, folded: Double): Double = 1 - smoothstep(folded - 1.8, folded, t)

        /** The drop's light entering the stone: 0 … 1 by its strike. */
        fun entered(c: ChantTimeline.Cycle, t: Double): Double = smoothstep(c.aum - 0.3, c.aum, t)

        /** ∫ smoothstep from `at` over `over` seconds, at `t`: for speeds that change gently. */
        fun eased(t: Double, at: Double, over: Double): Double {
            val x = (t - at) / over
            return over * if (x <= 0) 0.0 else if (x < 1) x * x * x - x * x * x * x / 2 else x - 0.5
        }

        /**
         * How much of the drop's light the stone has taken in: nothing as it strikes, then growing evenly through "Aum"
         * as its trail fades down the beam into the stone.
         */
        fun intake(c: ChantTimeline.Cycle, t: Double): Double = smoothstep(c.aum, c.namah + 0.5, t)

        /**
         * The aura's charge, the light about the stone: it builds as the drop's light feeds it and swells through
         * "Namah" to its peak; then it settles back as "Shivaya" opens the universe about it, and calms in the exhale.
         */
        fun charge(c: ChantTimeline.Cycle, t: Double): Double {
            val taken = 0.35 * intake(c, t)
            val swell = 0.65 * smoothstep(c.namah - 0.3, c.namah + 0.7 * (c.shivaya - c.namah), t)
            val settled = 1 - 0.5 * smoothstep(c.shivaya - 0.2, c.shivaya + 1.5, t)
            return (taken + swell) * settled * (1 - smoothstep(c.voiceEnd - 0.3, c.voiceEnd + 2.5, t))
        }

        /**
         * Frame 4's vibrant glow about the stone, spreading out from its foot through "Namah" (0 … 1), and drawn back
         * in as the universe collapses.
         */
        fun glowing(timings: AumTuning.Timings, c: ChantTimeline.Cycle, t: Double, folded: Double): Double =
            smoothstep(c.namah - 0.45, c.shivaya, t) * (1 - fold(timings, c, t, folded))

        /**
         * The universe to the fore from "Shivaya" on (0 … 1): brighter among the clouds, softer close about the stone.
         * It stays so as the universe collapses (the softened light about the stone must not flare back as it goes).
         */
        fun cosmos(c: ChantTimeline.Cycle, t: Double): Double = smoothstep(c.shivaya, c.shivaya + 1.5, t)

        /** The aura's clock: seconds since "Aum", running 1.6× through "Namah", 2× at the peak, back to 1× as it calms. */
        fun energy(c: ChantTimeline.Cycle, t: Double): Double =
            (t - c.aum) + 0.6 * eased(t, c.namah, maxOf(c.shivaya - c.namah, 0.3)) + 0.4 * eased(t, c.shivaya, 1.0) -
                1.0 * eased(t, c.voiceEnd, 3.0)

        /** When the expansion is at its fullest and turns to collapse: as the voice ends. */
        fun turn(c: ChantTimeline.Cycle): Double = c.voiceEnd - 0.2

        /**
         * How much of the universe is seen at `t` (0 … 1): it stirs late in "Namah", gathering pace ever faster, its
         * acceleration greatest exactly as "Shivaya" sounds; it bursts out for a moment longer and is nearly all out
         * about 1.5 s later, then lives, still opening very slowly, through the held vowel to the turn as the voice
         * ends. Then it collapses, quickly at first, slowing down slowly into darkness by `folded`.
         */
        fun seen(timings: AumTuning.Timings, c: ChantTimeline.Cycle, t: Double, folded: Double): Double {
            val a = c.namah
            val s = c.shivaya
            val top = turn(c)
            val lead = maxOf(s - a, 0.5)
            val rest = maxOf(top - s, 1.0)
            val k = timings.gathering
            val T = timings.slowing
            // its pace: a power of time until "Shivaya"; after it (1 + βτ)·e^(−τ/T) times the pace there, which carries
            // the same pace and acceleration on, peaks and dies away; scaled so it is whole at the turn
            val beta = k / lead + 1 / T
            fun after(tau: Double): Double {
                val d = exp(-tau / T)
                return T * (1 - d) + beta * T * T * (1 - d * (1 + tau / T))
            }
            val pace = 1 / (lead / (k + 1) + after(rest))
            if (t <= a) return 0.0
            if (t <= s) return pace * lead / (k + 1) * ((t - a) / lead).pow(k + 1)
            if (t <= top) return pace * (lead / (k + 1) + after(t - s))
            return 1 - fold(timings, c, t, folded)
        }

        /** How far the universe has collapsed (0 … 1): from the turn, quickly at first, slowing slowly, done by `folded`. */
        fun fold(timings: AumTuning.Timings, c: ChantTimeline.Cycle, t: Double, folded: Double): Double {
            val top = turn(c)
            val span = maxOf(folded - top, 1.0)
            val y = (t - top) / span
            if (y <= 0) return 0.0
            if (y >= 1) return 1.0
            val on = timings.turning / span
            val course = eased(y, 0.0, on) / (1 - on / 2)
            return 1 - (1 - course).pow(timings.settling)
        }

        /**
         * The universe's spread (Kindle.metal's stage 0.55 … 1.2) at which this much of it is seen on the screen: what
         * is seen, how far its light reaches and how much of it there is, does not follow the spread evenly (its light
         * comes in a burst, and past ~0.85 it has filled the screen), so the pace is set in what is seen and turned
         * back into spread here. Measured from rendered frames.
         * (Its first knot starts the spread below the universe's first light, so the glow running ahead of its front
         * comes in gently, never in a frame; and the knots are joined by a smooth monotone curve, so the spread never
         * changes pace with a jolt.)
         */
        val spreadAt = listOf(
            0.45, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80, 0.85, 0.90, 0.95, 1.00, 1.05, 1.10, 1.15, 1.20,
        )
        val seenAt = listOf(
            0.000, 0.060, 0.144, 0.339, 0.551, 0.746, 0.881, 0.932, 0.958, 0.975, 0.986, 0.993, 0.997, 0.998, 1.000,
        )

        /** The curve's slope at each knot (Fritsch–Carlson: monotone, no overshoot). */
        val spreadSlope: List<Double> = run {
            val x = seenAt
            val y = spreadAt
            val n = x.size
            val h = (0 until n - 1).map { x[it + 1] - x[it] }
            val d = (0 until n - 1).map { (y[it + 1] - y[it]) / h[it] }
            val m = DoubleArray(n)
            m[0] = d[0]
            m[n - 1] = d[n - 2]
            for (k in 1 until n - 1) {
                if (d[k - 1] * d[k] <= 0) continue
                val w1 = 2 * h[k] + h[k - 1]
                val w2 = h[k] + 2 * h[k - 1]
                m[k] = (w1 + w2) / (w1 / d[k - 1] + w2 / d[k])
            }
            m.toList()
        }

        fun spread(seen: Double): Double {
            val first = 0.01                                  // the spread rises unseen to the curve's start
            if (seen <= 0) return 0.0
            if (seen < first) return spreadAt[0] * seen / first
            val v = minOf(seen, 1.0)
            var i = 1
            while (i < seenAt.size - 1 && seenAt[i] < v) i += 1
            val x0 = if (i == 1) first else seenAt[i - 1]
            val x1 = seenAt[i]
            val h = x1 - x0
            val f = ((v - x0) / h).coerceIn(0.0, 1.0)
            val y0 = spreadAt[i - 1]
            val y1 = spreadAt[i]
            val m0 = spreadSlope[i - 1] * h
            val m1 = spreadSlope[i] * h
            val f2 = f * f
            val f3 = f2 * f
            return (2 * f3 - 3 * f2 + 1) * y0 + (f3 - 2 * f2 + f) * m0 + (-2 * f3 + 3 * f2) * y1 + (f3 - f2) * m1
        }

        /**
         * The words, one at a time in one place: each gathers out of light as it is sung and has dissolved, drifting
         * up, by the moment the next sounds, so two are never legible at once; "Shivaya" stays through the held vowel
         * and goes with the exhale.
         */
        fun words(c: ChantTimeline.Cycle, t: Double): List<Word> {
            val spans = listOf(
                Triple(c.aum, c.namah - 0.45, 0.5), Triple(c.namah, c.shivaya - 0.45, 0.5),
                Triple(c.shivaya, c.voiceEnd - 0.5, 2.5),
            )
            return spans.map { (on, off, fade) ->
                val formed = smoothstep(on - 0.1, on + 0.8, t)
                val line = smoothstep(on + 0.1, on + 0.9, t)
                val gone = smoothstep(off, off + fade, t)
                Word(formed.toFloat(), gone.toFloat(), line.toFloat())
            }
        }
    }
}
