package app.chant.aumnamahshivaya.session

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
