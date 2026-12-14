package app.chant.aumnamahshivaya.playback

import android.os.Handler
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.chant.aumnamahshivaya.session.ChantPlayer.End
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.PlaybackClock
import app.chant.aumnamahshivaya.session.PresentationClock
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.PlaybackEvent
import kotlin.math.abs
import kotlin.math.pow

/** The log tag of the chant's playback: its loading and its failures. */
internal const val PLAYBACK_LOG = "ChantPlayback"

/**
 * One playing of a run's recording, as iOS's ChantRecording: the clock heard through the player (the loop's repeats
 * included), its fades, and how it ended. Media3ChantPlayer starts one for each run and lets it go when it ends; the
 * recording keeps its own time and reports how it ended, once (`onEnd`), after which it reports nothing.
 */
internal class ChantRecording(
    private val run: ChantSession.Run,
    private val player: ExoPlayer,
    private val handler: Handler,
    /** The voice's loudness through the recording, read in place of iOS's player meter (null: none, so no level). */
    private val loopLevel: LoopLevel?,
    private val onEnd: (End) -> Unit,
    private val onEvent: (PlaybackEvent) -> Unit,
    private val onClock: (PlaybackClock) -> Unit,
) : Player.Listener {
    /** Where it stands: playing (or paused) through the player, or let go. */
    private enum class State { ACTIVE, RELEASED }

    /**
     * A request to play (Begin, a resume) until the player answers it: asked, then playing (settled) or refused the
     * audio, which the player decides on its own thread after `play()` has returned.
     */
    private enum class PlayRequest { SETTLED, ASKED, REFUSED }

    /** The fade away on Stop: when it began (uptime, ms) and from what volume. */
    private data class StopFade(val startedAt: Long, val volume: Float)

    private val mediaId = run.id.toString()
    private var state = State.ACTIVE
    private var playRequest = PlayRequest.SETTLED
    private var completedLoops = 0L
    private var stopFade: StopFade? = null
    /** The volume the fades scale: 1, unless a debug jump asked for another. */
    private var volume = 1f
    /** Debug: where a freeze holds the clock (session seconds); null unless frozen. */
    private var frozenAt: Double? = null
    private val tick = Runnable(::updatePosition)
    private val presentation = PresentationClock()
    private var level = 0.0
    /** When the level was last asked (System.nanoTime, in seconds); null before the first time. */
    private var levelSampledAt: Double? = null

    /** Plays from the start, rising in over [FADE_IN] seconds. */
    fun start() {
        player.addListener(this)
        try {
            val item = MediaItem.Builder()
                .setMediaId(mediaId)
                .setUri("asset:///${run.chant.recordingFile}")
                .setMediaMetadata(MediaMetadata.Builder().setTitle(run.chant.title).build())
                .build()
            player.volume = 0f
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.setMediaItem(item)
            player.prepare()
            play()
        } catch (failure: IllegalStateException) {
            Log.w(TAG, "Could not prepare the recording", failure)
            finish(End.Failed)
        }
    }

    /** Plays on from where it paused; a refusal of the audio is reported (PlaybackEvent.Refused). */
    fun resume() {
        if (state == State.RELEASED) return
        play()
    }

    private fun play() {
        playRequest = PlayRequest.ASKED
        player.play()
    }

    /** Stop: it fades away over [STOP_FADE] seconds while it plays, or ends at once if it doesn't. */
    fun fadeAway() {
        if (state == State.RELEASED) return
        if (!player.isPlaying) {
            finish(End.Stopped)
            return
        }
        stopFade = StopFade(SystemClock.uptimeMillis(), player.volume)
        tick.run()
    }

    /** Debug (DebugLaunch): jumps `to` seconds into the session at once, its repeats included, at `volume`. */
    fun jump(to: Double, volume: Float) {
        if (state == State.RELEASED) return
        val duration = run.timeline.duration
        completedLoops = (to / duration).toLong()
        this.volume = volume
        presentation.reset()
        player.seekTo(((to % duration) * 1_000).toLong())
        updatePosition()
    }

    /**
     * Debug (DebugLaunch): holds the session's screen at `at` seconds (iOS: freeze): its clock stays there, it is silent,
     * and once it plays its player pauses without the session hearing of it, so the session stays as it plays.
     */
    fun freeze(at: Double) {
        if (state == State.RELEASED) return
        frozenAt = at
        volume = 0f
        player.volume = 0f
    }

    /** Elapsed session time, in seconds, the loop's repeats included (or where a debug freeze holds it). */
    fun clock(): PlaybackClock {
        frozenAt?.let { return PlaybackClock(it, System.nanoTime(), false) }
        val elapsed = elapsed(completedLoops, run.timeline.duration, player.currentPosition)
        return PlaybackClock(elapsed, System.nanoTime(), player.isPlaying)
    }

    /**
     * Smoothed loudness of the voice right now, 0…1: rising quickly, falling slowly, by the time since it was last asked
     * (the steps are a 60th of a second's), so the response is the same at any frame rate. As iOS's, which reads the
     * player's meter; here the loudness worked out ahead (LoopLevel) at the recording's place in its file.
     */
    fun sampleLevel(): Double {
        val nowNanos = System.nanoTime()
        val now = nowNanos / 1e9
        val steps = levelSampledAt?.let { (now - it).coerceIn(0.0, 0.1) * 60 } ?: 1.0
        levelSampledAt = now
        val at = presentation.elapsedAt(nowNanos)?.rem(run.timeline.duration) ?: player.currentPosition / 1_000.0
        val target = if (player.isPlaying) loopLevel?.at(at) ?: 0.0 else null
        level = smoothed(level, target, steps)
        return level
    }

    /** Lets go of the player's callbacks and its tick. Nothing is reported after. */
    fun release() {
        state = State.RELEASED
        player.removeListener(this)
        handler.removeCallbacks(tick)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem?.mediaId == mediaId && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
            completedLoops++
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) return
        // a play asked for that the player drops for the audio focus was refused it (Media3 decides the focus on its
        // own thread, after play() has returned); reported in onEvents, which follows in the same batch
        playRequest = if (
            playRequest == PlayRequest.ASKED && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
        ) PlayRequest.REFUSED else PlayRequest.SETTLED
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (state == State.RELEASED || player.currentMediaItem?.mediaId != mediaId) return
        if (!events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED,
            )
        ) return
        if (playRequest == PlayRequest.REFUSED) {
            playRequest = PlayRequest.SETTLED
            onEvent(PlaybackEvent.Refused)
            updatePosition()
            return
        }
        // another app took the audio for a while (a phone call): the session pauses, and stays paused after, as iOS's
        if (player.playWhenReady &&
            player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
        ) {
            onEvent(PlaybackEvent.Interrupted)
            return
        }
        when (player.playbackState) {
            Player.STATE_READY -> {
                // Media3 reports whole milliseconds. The asset's exact duration drives the cue clock.
                if (abs(player.duration / 1_000.0 - run.timeline.duration) > 0.002) {
                    Log.w(TAG, "Audio and timing durations differ for ${run.chant}")
                    finish(End.CueMismatch)
                    return
                }
                if (player.isPlaying) {
                    playRequest = PlayRequest.SETTLED
                    onEvent(PlaybackEvent.Playing)
                    if (frozenAt != null) player.pause()
                } else if (!player.playWhenReady && frozenAt == null) {
                    onEvent(PlaybackEvent.Paused)
                }
            }
            Player.STATE_ENDED -> {
                finish(End.Played(clock().elapsed))
                return
            }
            Player.STATE_BUFFERING, Player.STATE_IDLE -> Unit
        }
        updatePosition()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (state == State.RELEASED) return
        Log.w(TAG, "Chant playback failed", error)
        finish(End.Failed)
    }

    /** Fades the chant in at the start and out after its last recitation (or on Stop), and ends at the session's end. */
    private fun updatePosition() {
        handler.removeCallbacks(tick)
        if (state == State.RELEASED) return
        val clock = clock()
        val stop = stopFade
        val limit = run.limit
        when {
            stop != null -> {
                val fraction = (SystemClock.uptimeMillis() - stop.startedAt) / 1_000.0 / STOP_FADE
                if (fraction >= 1.0 || !clock.isAdvancing) {
                    finish(End.Stopped)
                    return
                }
                setVolume(fadingAway(stop.volume.toDouble(), fraction))
            }
            clock.isAdvancing -> {
                if (limit != null && reachedEnd(clock.elapsed, limit.endTime)) {
                    finish(End.Played(limit.endTime))
                    return
                }
                setVolume(volume(clock.elapsed, limit))
            }
        }
        onClock(if (frozenAt == null) presentation.read(clock) else clock)
        if (clock.isAdvancing) handler.postDelayed(tick, TICK_MILLISECONDS)
    }

    private fun setVolume(value: Double) {
        val level = value.coerceIn(0.0, 1.0).toFloat() * volume
        if (player.volume != level) player.volume = level
    }

    /** It ended by itself, or was stopped: lets go of the player and reports how, once. */
    private fun finish(end: End) {
        if (state == State.RELEASED) return
        release()
        player.stop()
        player.clearMediaItems()
        onEnd(end)
    }

    companion object {
        private const val TAG = PLAYBACK_LOG

        /** Seconds the chant takes to rise in at the start. */
        private const val FADE_IN = 2.5

        /** Seconds it takes to fade away on Stop. */
        private const val STOP_FADE = 0.8

        /** How often the clock and the fades are updated while it plays (Handler's milliseconds). */
        private const val TICK_MILLISECONDS = 100L

        /**
         * The chant's volume `elapsed` seconds into the session, 0…1 (before a debug jump's): rising over [FADE_IN] at
         * the start, and falling linearly after the last recitation, from the limit's fadeAt to its endTime.
         */
        internal fun volume(elapsed: Double, limit: SessionPlan.Limit?): Double {
            val fadeIn = elapsed / FADE_IN
            val fadeOut = limit?.let { (it.endTime - elapsed) / (it.endTime - it.fadeAt) } ?: 1.0
            return minOf(fadeIn, fadeOut).coerceIn(0.0, 1.0)
        }

        /**
         * Whether `elapsed` seconds into the session is at its end (`endTime`, the limit's), which ChantSession reads as
         * complete; never, with no end (a loop).
         */
        internal fun reachedEnd(elapsed: Double, endTime: Double?): Boolean = endTime != null && elapsed >= endTime

        /**
         * Seconds into the session, its repeats included: `completedLoops` whole loops of `loopDuration` seconds, and the
         * player's position (milliseconds) into the one it is in.
         */
        internal fun elapsed(completedLoops: Long, loopDuration: Double, positionMillis: Long): Double =
            completedLoops * loopDuration + positionMillis / 1_000.0

        /** A Stop's fade, `fraction` of the way through [STOP_FADE]: falling linearly from the volume it stood at. */
        internal fun fadingAway(from: Double, fraction: Double): Double = from * (1 - fraction).coerceIn(0.0, 1.0)

        /**
         * The level `steps` 60ths of a second on from `level`, toward `target` (rising by a quarter of the way a step,
         * falling by 0.06), or with no target (not playing) dying away by 0.9 a step, as iOS's sampleLevel.
         */
        internal fun smoothed(level: Double, target: Double?, steps: Double): Double {
            if (target == null) return level * 0.9.pow(steps)
            val rate = if (target > level) 0.25 else 0.06
            return level + (target - level) * (1 - (1 - rate).pow(steps))
        }
    }
}
