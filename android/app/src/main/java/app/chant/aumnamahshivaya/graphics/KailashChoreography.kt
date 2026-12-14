package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.ChantTimeline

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
