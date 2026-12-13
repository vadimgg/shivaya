package app.chant.aumnamahshivaya.chant

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * The measured rhythm of a recording: one recitation after another, in seconds, as iOS's ChantTimeline. "Aum Namah
 * Shivaya"'s (tools/analyze.py) are each a breath of "Aum · Namah · Shivaaaya" followed by a long silent exhale; "Shiva
 * Shiva"'s (tools/rounds.py) are rounds of its melody, one straight after another. It keeps the recording's precision
 * so rounding does not accumulate over repeats.
 */
internal class ChantTimeline private constructor(
    /** "Aum Namah Shivaya"'s recitations, word by word. Shiva Shiva's words are stored separately from its rounds. */
    private val cycles: List<Cycle>,
    val duration: Double,
    /** When each recitation begins. */
    private val starts: DoubleArray,
    /** When each ends: the voice falls silent, or the next round begins. */
    private val ends: DoubleArray,
    private val shivaWordStarts: DoubleArray,
    private val shivaWordEnds: DoubleArray,
    private val shivaPhraseStarts: DoubleArray,
    val shivaVoiceCues: List<Span>,
    val cueSampleRate: Double,
) {
    /** One recitation of "Aum Namah Shivaya": when each word begins and when the voice ends, in seconds. */
    data class Cycle(val aum: Double, val namah: Double, val shivaya: Double, val voiceEnd: Double)

    /** A sung span in the recording, in seconds: a Shiva word or phrase. */
    data class Span(val start: Double, val end: Double)

    /** A Shiva phrase with its cues shifted to the pass in which it plays, and when the next one begins. */
    data class Phrase(val index: Int, val start: Double, val nextStart: Double)

    val hasShivaPhrases: Boolean get() = shivaPhraseStarts.isNotEmpty()

    /** The latest word during its measured span or the requested release after it. */
    fun shivaWord(at: Double, release: Double = 0.0): Span? {
        if (shivaWordStarts.isEmpty()) return null
        val pass = pass(at)
        val index = upperBound(shivaWordStarts, local(at, pass)) - 1 + pass * shivaWordStarts.size
        val i = cueIndex(index, shivaWordStarts.size)
        val offset = cueOffset(index, shivaWordStarts.size)
        if (i !in shivaWordStarts.indices || at >= shivaWordEnds[i] + offset + release) return null
        return Span(shivaWordStarts[i] + offset, shivaWordEnds[i] + offset)
    }

    /** The current Shiva phrase, with its cues shifted to the pass in which it plays. */
    fun shivaPhrase(at: Double): Phrase? {
        if (shivaPhraseStarts.isEmpty()) return null
        val pass = pass(at)
        val index = upperBound(shivaPhraseStarts, local(at, pass)) - 1 + pass * shivaPhraseStarts.size
        if (index < 0) return null
        return Phrase(index, cueTime(shivaPhraseStarts, index), cueTime(shivaPhraseStarts, index + 1))
    }

    /** The recitation sounding or last sounded at `at`; null before the first "Aum". */
    fun cycle(at: Double): Cycle? = cycle(index = started(at) - 1)

    /** A recitation in the session, with its cues shifted to the pass where it plays. */
    fun cycle(index: Int): Cycle? {
        if (index < 0 || cycles.isEmpty()) return null
        val c = cycles.getOrNull(cueIndex(index, cycles.size)) ?: return null
        val offset = cueOffset(index, cycles.size)
        return Cycle(c.aum + offset, c.namah + offset, c.shivaya + offset, c.voiceEnd + offset)
    }

    /** When recitation `of` (0-based) ends. */
    fun end(of: Int): Double = cueTime(ends, of)

    // Session length <-> count

    /** Recitation `count` (1-based) is done; the fade into silence begins. */
    fun fadeStart(count: Int): Double = end(of = clamp(count) - 1)

    /** Session length for `count` recitations: ends on the last one, resting a few seconds beyond it. */
    fun duration(count: Int): Double = fadeStart(count) + 5

    /** How many complete recitations fit into `forSeconds` (at least one). */
    fun count(forSeconds: Double): Int {
        var low = 1
        var high = maxOf(1, started(forSeconds))
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (duration(count = mid) <= forSeconds) low = mid else high = mid - 1
        }
        return low
    }

    fun clamp(n: Int): Int = maxOf(n, 1)

    // Position in the recording

    /** How many recitations have begun by `at`. */
    fun started(at: Double): Int {
        val pass = pass(at)
        return pass * starts.size + upperBound(starts, local(at, pass))
    }

    /** How many recitations have ended by `at`. */
    fun completed(at: Double): Int {
        val pass = pass(at)
        return pass * ends.size + upperBound(ends, local(at, pass))
    }

    // iOS's position(at:) and cueIndex return tuples, free in Swift; here each part is its own plain function, so the
    // frames' many calls allocate nothing

    /** The pass of the recording `at` falls in: 0 before the start (iOS: position(at:)'s first part). */
    private fun pass(at: Double): Int = if (at < 0) 0 else (at / duration).toInt()

    /** `at` within its `pass` of the recording (iOS: position(at:)'s second part). */
    private fun local(at: Double, pass: Int): Double = at - pass * duration

    /** Cue `index` of the session within the recording's `count` cues (iOS: cueIndex's first part). */
    private fun cueIndex(index: Int, count: Int): Int = if (index < 0) index else index % count

    /** How far cue `index` of the session is shifted, by the passes before it (iOS: cueIndex's second part). */
    private fun cueOffset(index: Int, count: Int): Double = if (index < 0) 0.0 else (index / count) * duration

    private fun cueTime(cues: DoubleArray, index: Int): Double =
        cues[cueIndex(index, cues.size)] + cueOffset(index, cues.size)

    private fun upperBound(cues: DoubleArray, time: Double): Int {
        var low = 0
        var high = cues.size
        while (low < high) {
            val mid = (low + high) / 2
            if (cues[mid] <= time) low = mid + 1 else high = mid
        }
        return low
    }

    companion object {
        /** A chant's timings from the app's assets (staged from shared/chant-assets); null if missing or malformed. */
        fun load(assets: AssetManager, chant: Chant): ChantTimeline? = assets.json(chant.timingFile, ::read)

        /**
         * A timing file, or null if it is malformed. The recording loops, so a session can run any number of
         * recitations: every file says `"repeats": true`, as iOS's ChantTimeline requires too.
         * chant-loop.json: `{"duration": s, "cycles": [[aum, namah, shivaya, voiceEnd, ya], …]}` (the fifth value, the
         * onset of "ya" in the held vowel, isn't used).
         * shiva-loop.json: `{"duration": s, "rounds": [[start, end], …], "chant": [[start, end], …],
         * "shivas": [[start, end], …], "swell": {"rate": n, "values": […]}}`. `chant` marks the sung phrase in each
         * round and `shivas` marks each word. The cue sample rate comes from the recording's swell data.
         */
        fun parse(json: String): ChantTimeline? = readJson(json, ::read)

        private fun read(file: JSONObject): ChantTimeline? {
            val duration = file.getDouble("duration")
            if (!(duration.isFinite() && duration > 0) || file.opt("repeats") != true) return null
            val cycles: List<Cycle>
            val starts: DoubleArray
            val ends: DoubleArray
            when {
                file.has("cycles") -> {
                    val rows = rows(file.getJSONArray("cycles"))
                    if (rows.isEmpty() || rows.any { it.size < 4 }) return null
                    cycles = rows.map { Cycle(it[0], it[1], it[2], it[3]) }
                    starts = cycles.map(Cycle::aum).toDoubleArray()
                    ends = cycles.map(Cycle::voiceEnd).toDoubleArray()
                }
                file.has("rounds") -> {
                    val rows = rows(file.getJSONArray("rounds"))
                    if (rows.isEmpty() || rows.any { it.size < 2 }) return null
                    cycles = emptyList()
                    starts = rows.map { it[0] }.toDoubleArray()
                    ends = rows.map { it[1] }.toDoubleArray()
                }
                else -> return null
            }
            // each recitation ends after it begins, all in order within the recording
            if (!ascending(starts, duration) || !ascending(ends, duration)) return null
            if (starts.indices.any { starts[it] >= ends[it] }) return null
            val cueSampleRate = file.optJSONObject("swell")?.getDouble("rate") ?: 1.0
            if (!(cueSampleRate.isFinite() && cueSampleRate > 0)) return null
            val shivas = file.optJSONArray("shivas")
            val words = orderedSpans(shivas)
            val phrases = orderedSpans(file.optJSONArray("chant"))
            // each word and phrase lasts a while, within the recording: ShivaLyrics' light divides by a word's length
            if ((words + phrases).any { it.end <= it.start || it.start < 0 || it.end > duration }) return null
            return ChantTimeline(
                cycles = cycles,
                duration = duration,
                starts = starts,
                ends = ends,
                shivaWordStarts = words.map(Span::start).toDoubleArray(),
                shivaWordEnds = words.map(Span::end).toDoubleArray(),
                shivaPhraseStarts = phrases.map(Span::start).toDoubleArray(),
                shivaVoiceCues = if (shivas == null) phrases else words,
                cueSampleRate = cueSampleRate,
            )
        }

        private fun rows(array: JSONArray): List<List<Double>> = List(array.length()) { array.getJSONArray(it).doubles() }

        /** Cues in order within the recording: the binary searches rely on it. */
        private fun ascending(cues: DoubleArray, duration: Double): Boolean =
            cues.indices.all { cues[it] in 0.0..duration && (it == 0 || cues[it - 1] <= cues[it]) }

        private fun orderedSpans(array: JSONArray?): List<Span> =
            if (array == null) emptyList()
            else rows(array).filter { it.size >= 2 }.map { Span(it[0], it[1]) }.sortedBy(Span::start)
    }
}
