package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.theme.Tokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.sin
import app.chant.aumnamahshivaya.theme.Color as TokenColor

/**
 * Plays only the weather. The two live chant backdrops stay underneath the transparent movie (iOS: BlizzardPlayback).
 * A muted ExoPlayer decodes kailash-blizzard.mp4 (its alpha beside its colour: tools/blizzard_android.py) into a
 * SurfaceTexture on the skies' GL context, whose frames BlizzardOverlay draws. Made and used on the main thread; it
 * holds its first frame ready while idle, and goes with `release` when the start screen does.
 */
@OptIn(UnstableApi::class)            // the decoders' order (MediaCodecSelector)
internal class BlizzardPlayback private constructor(context: Context) {
    /** The movie's frames as a GL texture (GL_TEXTURE_EXTERNAL_OES), made and used on the skies' GL thread only. */
    class Frames(val texture: Int, val surfaceTexture: SurfaceTexture) {
        /** SurfaceTexture's transform: the frame's coordinates to the texture's. */
        val transform = FloatArray(16)

        /** Whether its texture has been let go. */
        var state = State.MADE
            private set

        enum class State { MADE, RELEASED }

        /**
         * Takes the latest frame the decoder has sent (the context current), passing over any sent before it: a
         * SurfaceTexture hands its frames over one at a time, in order, so a drawing slower than the movie would fall
         * behind its clock.
         */
        fun latch() {
            // each take moves on by one frame, if one is waiting: until the frame stays the same
            var taken = 0
            do {
                val before = surfaceTexture.timestamp
                surfaceTexture.updateTexImage()
                taken += 1
            } while (surfaceTexture.timestamp != before && taken < MOST_WAITING)
            surfaceTexture.getTransformMatrix(transform)
        }

        private companion object {
            /** At most how many waiting frames one drawing passes over. */
            const val MOST_WAITING = 16
        }

        fun release() {
            if (state == State.RELEASED) return
            state = State.RELEASED
            surfaceTexture.release()
            GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
        }
    }

    /** Whether the movie has been started (until reset): only an idle player is primed for the next start. */
    private enum class State { IDLE, PLAYING, RELEASED }

    private var state = State.IDLE
    private var surface: Surface? = null

    private val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setMediaCodecSelector(decoders))
        .build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_OFF
        playWhenReady = false
        setMediaItem(MediaItem.fromUri("asset:///$MOVIE"))
    }

    /** The texture the decoder draws into, once the GL thread has made it (null before, or with no GL context). */
    private var frames: Frames? = null

    /** Whether the movie's frames can be drawn: not yet, ready at the movie's size, or never (its player failed). */
    sealed interface Readiness {
        /** Its texture or its first frame still to come. */
        data object Waiting : Readiness

        /** Its frames, the movie `width` × `height` px (both halves). */
        class Ready(val frames: Frames, val width: Int, val height: Int) : Readiness

        /** No frame to come: the player failed before giving one. */
        data object Failed : Readiness
    }

    /** Whether its frames can be drawn yet (on the main thread). */
    val readiness: Readiness
        get() {
            val frames = frames
            val video = player.videoSize
            if (frames != null && video.width != 0 && video.height != 0) return Readiness.Ready(frames, video.width, video.height)
            return if (player.playerError != null) Readiness.Failed else Readiness.Waiting
        }

    /** Its texture's making, cancelled by `release` (the texture then let go on the GL thread). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        // the texture first, on the GL thread; then the player decodes into it, priming its first frame
        scope.launch {
            val made = SkyContext.call(undo = { made -> made?.release() }) {
                SkyContext.externalTexture()?.let { Frames(it, SurfaceTexture(it)) }
            }
            if (made == null) {
                Log.w(TAG, "No GL context: the blizzard isn't drawn")
                return@launch
            }
            frames = made
            surface = Surface(made.surfaceTexture).also(player::setVideoSurface)
            player.prepare()
        }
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
        player.release()
        surface?.release()
        surface = null
        frames?.let { SkyContext.run(it::release) }
        frames = null
    }

    companion object {
        private const val TAG = "Blizzard"
        private const val MOVIE = "kailash-blizzard.mp4"

        /** The movie's size (both halves, px) and frame rate, as tools/blizzard_android.py writes it. */
        // TODO: [simplify] Confirm on a phone whether `decoders` is still needed. Media3 1.11.1's bytecode doesn't do
        //  it for us: MediaCodecVideoRenderer.getDecoderInfos sorts by MediaCodecUtil.getDecoderInfosSortedByFormatSupport,
        //  whose score is MediaCodecInfo.isFormatFunctionallySupported (MIME type, profile without its level, bit depth:
        //  not isFormatSupported's size and rate, which only getDecoderInfosSortedByFullFormatSupport, unused there,
        //  scores), and DefaultRenderersFactory doesn't fall back to the next decoder. So the default plays the first
        //  H.264 decoder that takes High profile, whatever its limits. If a phone whose hardware decoder stops short of
        //  1108 × 1206 at 60 fps plays the movie smoothly anyway, drop `decoders`, these three copies of the movie's
        //  numbers (which go stale silently if the movie is re-encoded), the @OptIn and the README's sentence.
        private const val MOVIE_WIDTH = 1108
        private const val MOVIE_HEIGHT = 1206
        private const val MOVIE_RATE = 60.0

        /**
         * The decoders that say they can play the movie's size at its rate first, the rest after, each group in the
         * system's order: ExoPlayer otherwise takes the first H.264 decoder whatever its limits (a phone's hardware
         * decoder can stop short of 60 frames a second at this size, where its software one doesn't).
         */
        private val decoders = MediaCodecSelector { mimeType, secure, tunneling ->
            val all = MediaCodecUtil.getDecoderInfos(mimeType, secure, tunneling)
            val (able, rest) = all.partition { it.isVideoSizeAndRateSupportedV21(MOVIE_WIDTH, MOVIE_HEIGHT, MOVIE_RATE) }
            able + rest
        }

        /** How long the movie's clock may stand still before waiting gives up (ns). */
        private const val STALL = 2_000_000_000L

        /** The snow's player, or null if the movie isn't in the assets (as iOS's init?). */
        fun create(context: Context): BlizzardPlayback? {
            if (!context.assets.has(MOVIE)) {
                Log.w(TAG, "$MOVIE missing: the change of chant doesn't snow")
                return null
            }
            return BlizzardPlayback(context.applicationContext)
        }

        private fun AssetManager.has(name: String): Boolean = try {
            open(name).close()
            true
        } catch (_: IOException) {
            false
        }
    }
}

/**
 * Gives the movie's sparse leading and trailing snow a direction at the edges of the screen (iOS: BlizzardWeather): the
 * edge flakes beneath the movie, which only its loose snow at the start and end passes through a feather. Drawn each
 * frame while it snows; hidden, and held, while clear.
 */
@Composable
internal fun BlizzardWeather(movie: BlizzardPlayback, weather: BlizzardWeather.Weather) {
    val snowing = weather == BlizzardWeather.Weather.SNOWING
    val frame = frameTime(paused = !snowing)
    val elapsed = { if (snowing) movie.elapsed else 0.0 }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (snowing) 1f else 0f }) {
        Canvas(Modifier.fillMaxSize()) {
            frame.value
            val t = elapsed()
            if (t < 0.72 || t > 2.32) drawEdgeFlakes(t)
        }
        BlizzardOverlay(movie, if (snowing) Playback.PLAYING else Playback.PAUSED) {
            val t = elapsed()
            BlizzardOverlay.Mask(entrance = smoothstep(0.0, 0.60, t).toFloat(), departure = smoothstep(2.40, 3.20, t).toFloat())
        }
    }
}

internal object BlizzardWeather {
    /** Whether the change of chant snows: its movie followed and shown, or held and hidden. */
    enum class Weather { SNOWING, CLEAR }
}

private val streak = TokenColor(Tokens.Color.blizzardStreak)

private fun DrawScope.drawEdgeFlakes(t: Double) {
    val leading = t < 0.72
    for (i in 0 until 14) {
        // Stagger the trajectories so the flakes cross the edge one at a time.
        val lane = ((i * 5) % 14) / 13.0
        val order = i / 13.0
        val age: Double
        val x: Double
        val y: Double
        val opacity: Double
        if (leading) {
            age = t - 0.28 * order
            x = -0.045 + (0.58 + 0.34 * lane) * age
            y = 0.69 + 0.34 * lane - 0.38 * age
            opacity = 1 - smoothstep(0.46, 0.72, t)
        } else {
            val exitAt = 2.92 + 0.29 * order
            age = t - (exitAt - 0.76)
            val xSpeed = 0.57 + 0.28 * lane
            x = 1.035 + xSpeed * (t - exitAt)
            y = 0.055 + 0.24 * lane - 0.44 * (t - exitAt)
            opacity = smoothstep(2.32, 2.57, t) * smoothstep(0.06, 0.33, age)
        }
        if (age < 0 || opacity <= 0) continue
        val width = (0.50 + 0.55 * lane).toFloat() * density                     // pt, as iOS's
        val center = Offset(
            (x * size.width).toFloat(),
            (y * size.height).toFloat() + 2.5f * density * sin(age * 8 + i).toFloat(),
        )
        drawLine(
            streak.copy(alpha = ((0.26 + 0.31 * lane) * opacity).toFloat()),
            start = Offset(center.x - width, center.y + width), end = center, strokeWidth = width, cap = StrokeCap.Round,
        )
    }
}

/**
 * The movie over the skies (iOS: BlizzardOverlay, an AVPlayerLayer filling its view aspect-filled): a translucent sky
 * view drawing the movie's latest frame each display frame while `playback` plays, its colour and alpha put back
 * together, through `mask`'s feather (blizzardFragment.frag).
 */
@Composable
internal fun BlizzardOverlay(movie: BlizzardPlayback, playback: Playback, mask: () -> BlizzardOverlay.Mask) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentMask by rememberUpdatedState(mask)
    val currentMovie by rememberUpdatedState(movie)
    AndroidView(
        factory = { context ->
            val assets = context.applicationContext.assets
            SkyView(context, lifecycle, SkyView.Opacity.TRANSLUCENT).apply {
                frame = {
                    when (val movie = currentMovie.readiness) {
                        BlizzardPlayback.Readiness.Waiting ->
                            SkyView.Frame(key = null, framesPerSecond = 60) { _, _ -> SkyView.Drawn.WAITING }
                        BlizzardPlayback.Readiness.Failed ->
                            SkyView.Frame(key = null, framesPerSecond = 60) { _, _ -> SkyView.Drawn.FAILED }
                        is BlizzardPlayback.Readiness.Ready -> {
                            val m = currentMask()
                            SkyView.Frame(key = null, framesPerSecond = 60) { width, height ->
                                BlizzardOverlay.draw(
                                    assets, movie.frames, width, height, movie.width / 2f, movie.height.toFloat(), m,
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { it.playback = playback },
    )
}

internal object BlizzardOverlay {
    /** The feather's place: how far the snow has entered (0 … 1) and how far it has left (0 … 1). */
    data class Mask(val entrance: Float, val departure: Float)

    /** The overlay's program, made on the GL thread the first time the overlay draws. */
    private val program = GlOnce<SkyProgram>()

    private fun made(assets: AssetManager): SkyProgram? = program.get {
        SkyContext.program(assets, "kailashVertex.vert", "blizzardFragment.frag")?.let(::SkyProgram)
    }

    /**
     * Draws the movie's latest frame over the whole `width` × `height` px surface (on the GL thread), from the state
     * SkyContext.present starts each frame in.
     */
    fun draw(
        assets: AssetManager, frames: BlizzardPlayback.Frames, width: Int, height: Int, frameWidth: Float,
        frameHeight: Float, mask: Mask,
    ): SkyView.Drawn {
        if (frames.state == BlizzardPlayback.Frames.State.RELEASED) return SkyView.Drawn.FAILED
        val p = made(assets) ?: return SkyView.Drawn.FAILED
        frames.latch()
        GLES30.glUseProgram(p.name)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, frames.texture)
        GLES30.glUniform1i(p["movie"], 0)
        GLES30.glUniformMatrix4fv(p["transform"], 1, false, frames.transform, 0)
        GLES30.glUniform2f(p["size"], width.toFloat(), height.toFloat())
        GLES30.glUniform2f(p["frame"], frameWidth, frameHeight)
        GLES30.glUniform1f(p["entrance"], mask.entrance)
        GLES30.glUniform1f(p["departure"], mask.departure)
        SkyContext.drawFullScreen()
        return SkyView.Drawn.DRAWN
    }
}
