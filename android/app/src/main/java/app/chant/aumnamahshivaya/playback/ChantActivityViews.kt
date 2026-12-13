package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState.Phase
import app.chant.aumnamahshivaya.theme.Hours
import app.chant.aumnamahshivaya.theme.clock
import kotlin.math.roundToLong

// The lock screen's wording, as iOS's ChantActivityViews (its ContentState extension and ChantActivityTime.clock):
// Android's lock screen is the system's notifications (SystemPlayback, ChantLiveActivity), which show these words.

/** The word beside the time, as iOS's card. */
internal val ContentState.timeLabel: String
    get() = when (phase) {
        is Phase.Chanting -> if (phase.length == null) "chanting" else "left"
        is Phase.Paused -> "paused"
        is Phase.Meditating -> "in meditation"
        is Phase.Complete -> "chanted"
    }

/** "27 of 108 rounds", "27 rounds" when it plays until stopped; once done, "108 rounds · Shanti". */
internal fun ContentState.roundsLine(attributes: ChantActivityAttributes): String = when (phase) {
    is Phase.Meditating, is Phase.Complete -> "$count ${Chant.roundUnit(count)} · Shanti"
    is Phase.Chanting, is Phase.Paused -> attributes.total
        ?.let { total -> "$count of $total ${Chant.roundUnit(total)}" }
        ?: "$count ${Chant.roundUnit(count)}"
}

/**
 * The card's time, its word and its rounds on one line, for a notification's text: the time written out only while it
 * stands still ("28:14 paused · 27 of 108 rounds", "21:04 chanted · 108 rounds · Shanti"). A running time is the
 * system's to draw: the progress bar counting down a session with an end (so "27 of 108 rounds" alone), the
 * notification's chronometer in meditation ("in meditation · 108 rounds · Shanti"); looping, the word alone
 * ("chanting · 27 rounds").
 */
internal fun ContentState.line(attributes: ChantActivityAttributes): String {
    val rounds = roundsLine(attributes)
    return when (phase) {
        is Phase.Chanting -> if (phase.length == null) "$timeLabel · $rounds" else rounds
        is Phase.Paused -> "${ChantActivityTime.clock(phase.clock)} $timeLabel · $rounds"
        is Phase.Meditating -> "$timeLabel · $rounds"
        is Phase.Complete -> "${ChantActivityTime.clock(phase.length)} $timeLabel · $rounds"
    }
}

/** The card's time, as iOS's ChantActivityTime: here only its still form, written out. */
internal object ChantActivityTime {
    /** "28:14", "1:04:12". */
    fun clock(seconds: Double): String = clock(seconds.coerceAtLeast(0.0).roundToLong(), Hours.WHEN_NEEDED)
}
