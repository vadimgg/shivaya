package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * A muted player for the chant switch. The baked portrait clip goes straight to its view. The snow-only clip
 * keeps the live backdrops for wider windows, with its alpha decoded alongside the colour on the GL context.
 */
@OptIn(UnstableApi::class)
internal class BlizzardPlayback private constructor(context: Context, val clip: Clip) {
    enum class Clip(val asset: String, val width: Int, val height: Int) {
        BAKED("kailash-blizzard-baked.mp4", 720, 1280),
        SNOW_ONLY("kailash-blizzard.mp4", 1108, 1206),
    }

    /** Whether the movie has been started (until reset): only an idle player is primed for the next start. */
    private enum class State { IDLE, PLAYING, RELEASED }

    private var state = State.IDLE
    private var surface: Surface? = null
    var hasBakedFrame by mutableStateOf(false)
        private set

    private val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setMediaCodecSelector(decoders(clip)))
        .build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_OFF
        playWhenReady = false
        setMediaItem(MediaItem.fromUri("asset:///${clip.asset}"))
        if (clip == Clip.BAKED) addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { hasBakedFrame = true }
            override fun onPlayerError(error: PlaybackException) { hasBakedFrame = false }
        })
    }

    /** The texture the decoder draws into, once the GL thread has made it (null before, or with no GL context). */
    private var frames: BlizzardFrames? = null

    /** Whether the movie's frames can be drawn: not yet, ready at the movie's size, or never (its player failed). */
    sealed interface Readiness {
        /** Its texture or its first frame still to come. */
        data object Waiting : Readiness

        /** Its frames, the movie `width` × `height` px (both halves). */
        class Ready(val frames: BlizzardFrames, val serial: Long, val width: Int, val height: Int) : Readiness

        /** No frame to come: the player failed before giving one. */
        data object Failed : Readiness
    }

    /** Whether its frames can be drawn yet (on the main thread). */
    val readiness: Readiness
        get() {
            val frames = frames
            val video = player.videoSize
            if (frames != null && video.width != 0 && video.height != 0) {
                val serial = frames.serial
                if (serial > 0) return Readiness.Ready(frames, serial, video.width, video.height)
            }
            return if (player.playerError != null) Readiness.Failed else Readiness.Waiting
        }

    /** Its texture's making, cancelled by `release` (the texture then let go on the GL thread). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        if (clip == Clip.SNOW_ONLY) scope.launch {
            val made = SkyContext.call(undo = { made -> made?.release() }) {
                SkyContext.externalTexture()?.let { BlizzardFrames(it, SurfaceTexture(it)) }
            }
            if (made == null) {
                Log.w(TAG, "No GL context for the snow overlay")
                return@launch
            }
            frames = made
            attachSurface(Surface(made.surfaceTexture))
        }
    }

    fun attachSurface(output: Surface) {
        if (state == State.RELEASED) return
        detachSurface()
        surface = output
        player.setVideoSurface(output)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    fun detachSurface(output: Surface? = surface) {
        if (output == null || output != surface) return
        player.clearVideoSurface(output)
        // The snow-only path owns its Surface wrapper. Compose owns the separate video surface.
        if (clip == Clip.SNOW_ONLY) output.release()
        surface = null
        hasBakedFrame = false
    }

    /** Seconds into the movie. */
    val elapsed: Double get() = maxOf(0.0, player.currentPosition / 1000.0)

    fun start() {
        if (state == State.RELEASED) return
        state = State.PLAYING
        recover()
        player.play()
    }

    /**
     * Follows the movie's clock until `time` even when the first frame is late or playback briefly stalls: whether it
     * got there (not if it was reset, failed, or stalled for 2 s).
     */
    suspend fun wait(until: Double): Boolean {
        var deadline = System.nanoTime() + STALL
        var last = elapsed
        while (last < until) {
            if (state != State.PLAYING || player.playerError != null || System.nanoTime() >= deadline) return false
            delay(16)
            val now = elapsed
            if (now > last) deadline = System.nanoTime() + STALL
            last = now
        }
        return true
    }

    /** Stops the movie and goes back to its start, its first frame primed again for the next start. */
    fun reset() {
        if (state != State.PLAYING) return
        state = State.IDLE
        player.pause()
        player.seekTo(0)
        recover()
    }

    /**
     * Prepares the player again if it failed (its decoder taken back while the start screen sat in the background,
     * say): a failed player stays idle until it is prepared again.
     */
    private fun recover() {
        if (player.playerError == null || surface == null) return
        Log.w(TAG, "The movie failed (${player.playerError?.errorCodeName}): preparing it again")
        player.seekTo(0)
        player.prepare()
    }

    /** Lets go of the player and its texture: the start screen has gone. */
    fun release() {
        if (state == State.RELEASED) return
        state = State.RELEASED
        scope.cancel()
        detachSurface()
        player.release()
        frames?.let { SkyContext.run(it::release) }
        frames = null
    }

    companion object {
        private const val TAG = "Blizzard"
        private const val MOVIE_RATE = 30.0

        /** Prefer decoders that support the selected clip at its size and frame rate. */
        private fun decoders(clip: Clip) = MediaCodecSelector { mimeType, secure, tunneling ->
            val all = MediaCodecUtil.getDecoderInfos(mimeType, secure, tunneling)
            val (able, rest) = all.partition {
                // Goldfish reports support for the packed frame, then rejects its H.264 setup data.
                (clip == Clip.BAKED || it.name != "c2.goldfish.h264.decoder") &&
                    it.isVideoSizeAndRateSupportedV21(clip.width, clip.height, MOVIE_RATE)
            }
            able + rest
        }

        /** How long the movie's clock may stand still before waiting gives up (ns). */
        private const val STALL = 2_000_000_000L

        fun create(context: Context, viewport: Size): BlizzardPlayback? {
            val baked = Clip.BAKED
            val fits = viewport.width > 0 && viewport.height > 0 && viewport.width / viewport.height <= baked.width.toFloat() / baked.height
            val clip = if (fits && context.assets.has(baked.asset)) baked else Clip.SNOW_ONLY
            if (!context.assets.has(clip.asset)) {
                Log.w(TAG, "${clip.asset} missing: the change of chant doesn't snow")
                return null
            }
            return BlizzardPlayback(context.applicationContext, clip)
        }

        private fun AssetManager.has(name: String): Boolean = try {
            open(name).close()
            true
        } catch (_: IOException) {
            false
        }
    }
}
