package app.chant.aumnamahshivaya.playback

import android.os.Handler
import androidx.annotation.MainThread
import androidx.media3.exoplayer.ExoPlayer
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPlayer
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.PlaybackClock
import app.chant.aumnamahshivaya.session.PlaybackEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The session's player on ExoPlayer: it plays each run as a ChantRecording, reports the recording's events tagged with
 * its run, and publishes its clock. On the main thread, as ExoPlayer is built there.
 */
@MainThread
internal class Media3ChantPlayer(
    private val player: ExoPlayer,
    private val handler: Handler,
    private val onEvent: (Long, PlaybackEvent) -> Unit,
    private val onEnd: (Long, ChantPlayer.End) -> Unit,
) : ChantPlayer {
    /** The run's recording while it plays, paused or fading away. */
    private var recording: ChantRecording? = null

    private val latestClock = MutableStateFlow<PlaybackClock?>(null)

    /** Each chant's loudness through its loop (LoopLevel), once the assets are loaded: the recordings read it. */
    var loopLevels: Map<Chant, LoopLevel> = emptyMap()

    /**
     * The recording's latest clock: published on each of its ticks and when it plays, pauses or stops; null with no
     * recording. Screens extrapolate it to the frame's time (`PlaybackClock.elapsedAt`).
     */
    override val clock: StateFlow<PlaybackClock?> = latestClock.asStateFlow()

    override fun start(run: ChantSession.Run) {
        check(recording == null)
        val started = ChantRecording(
            run, player, handler, loopLevels[run.chant],
            onEnd = { end ->
                recording = null
                latestClock.value = null
                onEnd(run.id, end)
            },
            onEvent = { event -> onEvent(run.id, event) },
            onClock = { latestClock.value = it },
        )
        recording = started
        started.start()
    }

    override fun pause() = player.pause()

    /** Plays on; a refusal (the audio kept from it, as during a call) comes back as PlaybackEvent.Refused. */
    override fun resume() {
        recording?.resume()
    }

    override fun stop() {
        recording?.fadeAway()
    }

    override fun jump(to: Double, volume: Float) {
        recording?.jump(to, volume)
    }

    override fun freeze(at: Double) {
        recording?.freeze(at)
    }

    /** Smoothed loudness of the voice right now, 0…1 (ChantRecording.sampleLevel); 0 with no recording. */
    override fun sampleLevel(): Double = recording?.sampleLevel() ?: 0.0

    fun close() {
        recording?.release()
        recording = null
        latestClock.value = null
    }
}
