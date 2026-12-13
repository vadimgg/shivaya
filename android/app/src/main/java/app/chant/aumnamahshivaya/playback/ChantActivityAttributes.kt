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

/** Pause or resume the chant from outside its screen: the notification, the lock screen, headphones, a car. */
internal enum class ChantPlaybackAction { PAUSE, RESUME }

/** What became of a request to pause or resume: done, refused (already so, or it couldn't), or no session to act on. */
internal enum class ChantPlaybackOutcome { DONE, REFUSED, NOTHING_PLAYING }

/** The app's session as these requests reach it (ChantSession). */
internal interface ChantPlaybackHandler {
    /** Pauses or resumes the session `run`, or whichever is under way when it is null. */
    fun perform(action: ChantPlaybackAction, run: Long?): ChantPlaybackOutcome

    /** What a toggle would do now: pause while it plays, resume while paused; null with nothing under way. */
    val nextAction: ChantPlaybackAction?
}
