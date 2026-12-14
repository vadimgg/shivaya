package app.chant.aumnamahshivaya.session

import kotlinx.coroutines.flow.StateFlow

/**
 * The session's way to its recording (iOS's ChantSession holds its ChantRecording directly): Media3ChantPlayer plays it
 * in the service, and the tests put a spy in its place. The session asks for changes here and commits its phases when
 * the player reports them.
 */
internal interface ChantPlayer {
    /** The recording's latest clock (null with no recording): extrapolate it with `PlaybackClock.elapsedAt`. */
    val clock: StateFlow<PlaybackClock?>

    fun start(run: ChantSession.Run)
    fun pause()
    /**
     * Plays on from where it paused. Whether it may is decided later (the audio focus, on the player's thread): a
     * refusal comes back as PlaybackEvent.Refused.
     */
    fun resume()
    fun stop()

    /** Debug (DebugLaunch): jumps `to` seconds into the run's recording at once, at `volume` (0 silent … 1). */
    fun jump(to: Double, volume: Float)

    /** Debug (DebugLaunch): holds the session's screen at `at` seconds, silent, its phase as it plays. */
    fun freeze(at: Double)

    /** Smoothed loudness of the voice right now, 0…1 (iOS's ChantRecording.sampleLevel); 0 with no recording. */
    fun sampleLevel(): Double

    /**
     * How a run's recording ended (iOS's ChantRecording.End), reported once (ChantSession.onPlaybackEnded), after which
     * the player has let it go.
     */
    sealed interface End {
        /** Stopped: the listener's Stop faded it away. */
        data object Stopped : End
        data object Failed : End
        /** The recording's length differs from its timing file's. */
        data object CueMismatch : End
        /** It played to its end, or to the session's, `through` seconds in. */
        data class Played(val through: Double) : End
    }
}

/** What the player reports of a run while it goes on (ChantSession.onPlaybackEvent); how it ends is a ChantPlayer.End. */
internal sealed interface PlaybackEvent {
    data object Playing : PlaybackEvent
    data object Paused : PlaybackEvent
    /** Another app took the audio for a while (a phone call, as iOS's audio interruption). */
    data object Interrupted : PlaybackEvent
    /** The system refused it the audio as it was asked to play (at Begin or a resume, as during a call). */
    data object Refused : PlaybackEvent
}
