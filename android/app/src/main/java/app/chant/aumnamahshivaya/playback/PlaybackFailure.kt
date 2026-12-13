package app.chant.aumnamahshivaya.playback

/** Why a session couldn't start or go on, in words for the start screen (iOS's PlaybackFailure, where they match). */
internal enum class PlaybackFailure(val message: String) {
    /** Android's own (iOS stops at launch): the recording's timing file couldn't be read. */
    TIMINGS("Couldn’t load the chant’s timing cues."),
    CUE_MISMATCH("The chant recording doesn’t match its timing cues."),
    COULD_NOT_START("Couldn’t start the chant. Try again."),
    COULD_NOT_RESUME("Couldn’t resume the chant. Try again."),
    ENDED_EARLY("The recording ended before the chant was complete. Try again."),
    INTERRUPTED("The chant stopped unexpectedly. Try again."),
}
