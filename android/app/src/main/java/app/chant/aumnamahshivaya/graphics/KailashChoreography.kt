package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.ChantTimeline
import kotlin.math.abs

internal data class ShivaStorm(val time: Double, val atlasTime: Double, val phraseIndex: Int, val amount: Double)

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

internal data class KailashLight(
    val aware: Double = 1.0,
    val shiva: Double = 1.0,
    val storm: ShivaStorm? = null,
    /** On the start screen: seconds since its latest gust rose (ShivaGusts), or −1. */
    val gust: Double = -1.0,
) {
    companion object {
        val startScreen = KailashLight(shiva = 0.0)
    }
}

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
    private val gaps = listOf(12.6, 15.8, 11.4, 17.2, 13.7, 16.3, 11.9, 14.8)

    /** The latest gust to rise by some moment (null before the first), and the next. */
    data class Around(val last: Double?, val next: Double)

    /** The latest gust to rise by `since` (seconds into the screen), if any, and the next. */
    fun around(since: Double): Around {
        var at = first
        var k = 0
        var last: Double? = null
        while (at <= since) {
            last = at
            at += gaps[k % gaps.size]
            k += 1
        }
        return Around(last, at)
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

/**
 * Prepared once per recording, to the numbers in kailash.json (as iOS's KailashChoreography). Awareness holds its last
 * value while the storm follows repeating phrases.
 */
internal class KailashChoreography(private val timeline: ChantTimeline, tuning: KailashTuning) {
    private val storm = tuning.storm
    private val awareness = sampleAwareness(tuning.awareness)

    fun light(at: Double, stormAmount: Double = 0.0): KailashLight =
        KailashLight(aware = awareness(at), storm = storm(at, stormAmount))

    private fun awareness(at: Double): Double {
        if (awareness.isEmpty()) return 1.0
        // Awareness stays where it reached when the recording loops.
        val index = (at * timeline.cueSampleRate).coerceIn(0.0, awareness.lastIndex.toDouble())
        val left = index.toInt()
        val right = (left + 1).coerceAtMost(awareness.lastIndex)
        return awareness[left] + (awareness[right] - awareness[left]) * smoothstep(0.0, 1.0, index - left)
    }

    /** Reveal a little more a moment after each word, reaching full awareness by the last step. */
    private fun sampleAwareness(steps: KailashTuning.Awareness): FloatArray {
        val words = timeline.shivaVoiceCues
        if (words.isEmpty()) return FloatArray(0)
        val reach = steps.reach
        val rate = timeline.cueSampleRate
        var word = 0
        var from = 0.0
        var target = 0.0
        var start = -1e9

        fun level(time: Double): Double = from + (target - from) * smoothstep(start, start + steps.ease, time)

        return FloatArray((timeline.duration * rate).toInt() + 1) { index ->
            val time = index / rate
            while (word < words.size) {
                val cue = words[word].start + steps.delay
                if (cue > time) break
                val opensPhrase = word == 0 || words[word].start - words[word - 1].end > steps.phraseGap
                val breath = steps.breath * if (opensPhrase) steps.phraseBreath else 1.0
                val kept = if (word == reach.lastIndex) 1.0 else reach[minOf(word, reach.lastIndex)] - breath
                from = level(cue)
                target = maxOf(kept, target)
                start = cue
                word++
            }
            level(time).toFloat()
        }
    }

    /**
     * The baked storm's place for the phrase coming: it plays through the clip so that its sung phrase begins as the
     * recording's does, stretched to the time until the next phrase.
     */
    private fun storm(at: Double, amount: Double): ShivaStorm? {
        if (amount <= 0 || !timeline.hasShivaPhrases) return null
        val lead = storm.leadIn
        val phrase = timeline.shivaPhrase(at = at + lead)
            ?: return ShivaStorm(time = at, atlasTime = 0.0, phraseIndex = 0, amount = amount)
        val period = phrase.nextStart - phrase.start
        val atlasTime = storm.length * minOf((at + lead - phrase.start) / period, 1.0)
        return ShivaStorm(time = at, atlasTime = atlasTime, phraseIndex = phrase.index, amount = amount)
    }
}
