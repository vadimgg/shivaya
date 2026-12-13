package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.theme.Tokens

/**
 * What a session's screen shows of its picture, as iOS's SessionDisplay: the visuals, stillness, or stillness dimmed
 * nearly to black. It settles into stillness by itself after the rounds the run's visuals allow, unless the listener
 * chooses first; a choice eases from wherever the screen then stood. One for each run (ChantSession), sampled at the
 * chant's time.
 */
internal class SessionDisplay(run: ChantSession.Run, timings: AumTuning.Timings) {
    enum class Mode { VISUALS, STILLNESS, DIMMED }

    /**
     * What the picture follows: its opening image, while the visuals have been off from the start and the listener
     * hasn't asked for them; otherwise the chant.
     */
    enum class Picture { OPENING, CHANT }

    /** A word on screen: the visuals are settling by themselves, and a tap keeps them. */
    enum class Notice { SETTLING }

    data class Sample(
        /** What the screen shows, or is becoming. */
        val mode: Mode = Mode.VISUALS,
        /** 0 the full visuals … 1 stillness. */
        val stillness: Double = 0.0,
        /** 0 … 1 nearly black. */
        val dim: Double = 0.0,
        val picture: Picture = Picture.CHANT,
        val notice: Notice? = null,
    )

    /** How the screen begins: still, or with the visuals, settling after a few rounds or never. */
    private sealed interface Start {
        data object Still : Start
        data class Visuals(val settling: Settling?) : Start
    }

    /** When the visuals settle by themselves: a word from `noticeAt`, the stillness easing in about `settleAt`. */
    private data class Settling(val settleAt: Double, val noticeAt: Double)

    /** The listener's latest choice, made at `at` from where the screen then stood. */
    private data class Choice(val mode: Mode, val at: Double, val from: Sample)

    private val start: Start = when (val visuals = run.visuals) {
        ChantPreferences.Visuals.Throughout -> Start.Visuals(null)
        is ChantPreferences.Visuals.First -> Start.Visuals(settling(visuals.rounds, run, timings))
        ChantPreferences.Visuals.Off -> Start.Still
    }
    private var picture = if (run.visuals == ChantPreferences.Visuals.Off) Picture.OPENING else Picture.CHANT
    private var choice: Choice? = null

    /** The listener's choice, once made this session. */
    val chosen: Mode? get() = choice?.mode

    fun sample(at: Double): Sample {
        choice?.let { choice ->
            val still = if (choice.mode == Mode.VISUALS) 0.0 else 1.0
            val dim = if (choice.mode == Mode.DIMMED) 1.0 else 0.0
            if (picture == Picture.OPENING) return Sample(choice.mode, stillness = still, dim = dim, picture = picture)
            return Sample(
                choice.mode,
                stillness = ease(choice.from.stillness, still, choice.at, stillnessFade, at),
                dim = ease(choice.from.dim, dim, choice.at, dimFade, at),
                picture = picture,
            )
        }
        return when (val start = start) {
            Start.Still -> Sample(Mode.STILLNESS, 1.0, picture = picture)
            is Start.Visuals -> {
                val s = start.settling ?: return Sample(picture = picture)
                Sample(
                    if (at >= s.settleAt - 1) Mode.STILLNESS else Mode.VISUALS,
                    smoothstep(s.settleAt - 1, s.settleAt + 1.5, at),
                    picture = picture,
                    notice = if (at >= s.noticeAt && at < s.settleAt + 1.5) Notice.SETTLING else null,
                )
            }
        }
    }

    /**
     * The listener's choice from `at` on. Once the visuals have been asked for, the picture follows the chant for the
     * rest of the session, in stillness too.
     */
    fun choose(mode: Mode, at: Double) {
        choice = Choice(mode, at, sample(at))
        if (mode == Mode.VISUALS) picture = Picture.CHANT
    }

    companion object {
        /** How long the screen takes to settle into stillness, or to wake from it. */
        val stillnessFade = Tokens.Motion.Session.stillnessFade

        /** How long dimming takes, either way. */
        val dimFade = Tokens.Motion.Session.dimFade

        /**
         * Settles after `rounds` if the chant goes on beyond them: Aum once that recitation has folded back into the
         * dark (its word from the end of its voice); Shiva a second after that round (its word a few seconds before).
         */
        private fun settling(rounds: Int, run: ChantSession.Run, timings: AumTuning.Timings): Settling? {
            val limit = run.limit
            if (limit != null && limit.count <= rounds) return null
            val i = rounds - 1
            val end = run.timeline.end(of = i)
            return when (run.chant) {
                Chant.AUM_NAMAH_SHIVAYA -> Settling(KindleLight.folded(timings, run.timeline, i), noticeAt = end)
                Chant.SHIVA_SHIVA -> Settling(end + 1, noticeAt = end - 4)
            }
        }

        private fun ease(from: Double, to: Double, start: Double, seconds: Double, at: Double): Double =
            from + (to - from) * smoothstep(start, start + seconds, at)
    }
}
