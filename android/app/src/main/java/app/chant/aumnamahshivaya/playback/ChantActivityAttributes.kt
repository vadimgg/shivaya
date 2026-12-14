package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.chant.Chant

/**
 * A chant session on the lock screen, as iOS's ChantActivityAttributes: the chant, the session it shows (its run's
 * ID: its pause and resume act on that session only) and the rounds planned (null when it plays until stopped).
 * Android shows it as the media notification while the chant plays (SystemPlayback) and as a plain notification after
 * it (ChantLiveActivity).
 */
internal data class ChantActivityAttributes(val chant: Chant, val run: Long, val total: Int?) {
    /** Where the session stands, and the rounds begun (as the session counts them). */
    data class ContentState(val phase: Phase, val count: Int) {
        /** Where the session stands, with the times each state shows. */
        sealed interface Phase {
            /** Playing: counting down its `length` in seconds, or (looping, no length) counting up. */
            data class Chanting(val length: Double?) : Phase

            /** Held still: the seconds left of the session's `length`, or (looping, no length) the seconds chanted. */
            data class Paused(val clock: Double, val length: Double?) : Phase

            /** After the chant, in meditation: counting up from `since` (the wall clock, in milliseconds). */
            data class Meditating(val since: Long) : Phase

            /** After the chant: its length, in seconds. */
            data class Complete(val length: Double) : Phase
        }
    }
}
