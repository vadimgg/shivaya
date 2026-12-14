package app.chant.aumnamahshivaya.playback

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPlaybackAction
import app.chant.aumnamahshivaya.session.ChantPlaybackHandler
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToLong

/**
 * The system's side of a session, as iOS's SystemPlayback: what the media session (so the media notification, the lock
 * screen, headphones, a car) shows of the session and asks of it. It is the media session's player, over the ExoPlayer
 * the service owns, and shows the session rather than the recording: the chant's name, the card's line (its time's
 * word and its rounds), the chant's artwork and, for a session with an end, its length and the time it has reached
 * (not the loop file's), so the system's progress bar is the session's. It offers play and pause alone, which go to
 * the session shown (`handler`), as iOS's Live Activity button does: a press meant for an earlier session does nothing.
 */
@UnstableApi
internal class SystemPlayback(
    player: Player,
    private val handler: ChantPlaybackHandler,
    /** Each chant's artwork, as PNG bytes. */
    private val artwork: (Chant) -> ByteArray?,
) : ForwardingSimpleBasePlayer(player) {
    /** What it shows: nothing (the recording as the player has it), or a session with its time read now. */
    private sealed interface Shown {
        data object Nothing : Shown

        data class Session(
            val attributes: ChantActivityAttributes,
            val state: ChantActivityAttributes.ContentState,
            val elapsed: () -> Double,
        ) : Shown
    }

    private var shown: Shown = Shown.Nothing

    /** The session `attributes` where `state` says, its time (session seconds) read from `elapsed` when asked. */
    fun show(attributes: ChantActivityAttributes, state: ChantActivityAttributes.ContentState, elapsed: () -> Double) {
        val current = shown
        if (current is Shown.Session && current.attributes == attributes && current.state == state) return
        shown = Shown.Session(attributes, state, elapsed)
        invalidateState()
    }

    /** Nothing under way. */
    fun clear() {
        if (shown == Shown.Nothing) return
        shown = Shown.Nothing
        invalidateState()
    }

    override fun getState(): State {
        val base = super.getState().buildUpon().setAvailableCommands(COMMANDS)
        val session = shown as? Shown.Session ?: return base.build()
        val (attributes, state, elapsed) = session
        val length = length(state.phase)
        val metadata = MediaMetadata.Builder()
            .setTitle(attributes.chant.latin)
            .setArtist(state.line(attributes))
            .apply { artwork(attributes.chant)?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }
            .build()
        val item = MediaItemData.Builder(attributes.run)
            .setMediaItem(MediaItem.Builder().setMediaId(attributes.run.toString()).setMediaMetadata(metadata).build())
            .setMediaMetadata(metadata)
            .setDurationUs(durationUs(length))
            .setIsSeekable(false)
            .setIsDynamic(false)
            .build()
        return base
            .setPlaylist(listOf(item))
            .setCurrentMediaItemIndex(0)
            .setContentPositionMs { positionMs(elapsed(), length) }
            .setContentBufferedPositionMs { positionMs(elapsed(), length) }
            .setTotalBufferedDurationMs { 0 }
            .setRepeatMode(Player.REPEAT_MODE_OFF)
            .clearPositionDiscontinuity()
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val session = shown as? Shown.Session
        if (session != null) {
            val action = if (playWhenReady) ChantPlaybackAction.RESUME else ChantPlaybackAction.PAUSE
            handler.perform(action, session.attributes.run)
        }
        return Futures.immediateVoidFuture()
    }

    /** The service owns the ExoPlayer and releases it. */
    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    companion object {
        /** Play and pause, and what the system reads to show the session. */
        val COMMANDS: Player.Commands by lazy {
            Player.Commands.Builder()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_GET_METADATA)
                .build()
        }

        /** The session's length in seconds while it plays or is paused: null when it plays until stopped. */
        fun length(phase: ChantActivityAttributes.ContentState.Phase): Double? = when (phase) {
            is ChantActivityAttributes.ContentState.Phase.Chanting -> phase.length
            is ChantActivityAttributes.ContentState.Phase.Paused -> phase.length
            is ChantActivityAttributes.ContentState.Phase.Meditating,
            is ChantActivityAttributes.ContentState.Phase.Complete -> null
        }

        /** The duration the system shows, in microseconds: the session's length, or unknown when it loops. */
        fun durationUs(length: Double?): Long = length?.let { (it * 1_000_000).roundToLong() } ?: C.TIME_UNSET

        /** The position the system shows, in milliseconds: the session's time, within its length when it has one. */
        fun positionMs(elapsed: Double, length: Double?): Long {
            val within = elapsed.coerceIn(0.0, length ?: Double.MAX_VALUE)
            return (within * 1_000).roundToLong()
        }
    }
}
