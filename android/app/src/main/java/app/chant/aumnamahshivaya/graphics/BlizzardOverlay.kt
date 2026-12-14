package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.opengl.GLES11Ext
import android.opengl.GLES30
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.theme.Color as TokenColor
import app.chant.aumnamahshivaya.theme.Tokens
import kotlin.math.sin

/**
 * Gives the movie's sparse leading and trailing snow a direction at the edges of the screen (iOS: BlizzardWeather): the
 * edge flakes beneath the movie, which only its loose snow at the start and end passes through a feather. Drawn each
 * frame while it snows; hidden, and held, while clear.
 */
@Composable
internal fun BlizzardWeather(movie: BlizzardPlayback, weather: BlizzardWeather.Weather) {
    val snowing = weather == BlizzardWeather.Weather.SNOWING
    val frame = frameTime(paused = !snowing, minimumInterval = 1.0 / BlizzardWeather.FRAMES_PER_SECOND)
    val elapsed = { if (snowing) movie.elapsed else 0.0 }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (snowing) 1f else 0f }) {
        Canvas(Modifier.fillMaxSize()) {
            frame.value
            val t = elapsed()
            if (t < 0.72 || t > 2.32) drawEdgeFlakes(t)
        }
        if (movie.clip == BlizzardPlayback.Clip.SNOW_ONLY) {
            BlizzardOverlay(movie, if (snowing) Playback.PLAYING else Playback.PAUSED) {
                val t = elapsed()
                BlizzardOverlay.Mask(entrance = smoothstep(0.0, 0.60, t).toFloat(), departure = smoothstep(2.40, 3.20, t).toFloat())
            }
        }
    }
}

internal object BlizzardWeather {
    const val FRAMES_PER_SECOND = 30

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
 * view drawing the movie's latest frame at the transition's pace while `playback` plays, its colour and alpha put back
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
            // The soft snow overlays two live scenes. A smaller buffer saves fill rate in the crossfade.
            SkyView(context, lifecycle, SkyView.Opacity.TRANSLUCENT, SkyView.Resolution.ARTWORK_720).apply {
                frame = {
                    // Inspect each display tick so decoded frames appear promptly, then skip identical draws.
                    when (val movie = currentMovie.readiness) {
                        BlizzardPlayback.Readiness.Waiting ->
                            SkyView.Frame(key = null, framesPerSecond = DISPLAY_RATE) { _, _ -> SkyView.Drawn.WAITING }
                        BlizzardPlayback.Readiness.Failed ->
                            SkyView.Frame(key = null, framesPerSecond = DISPLAY_RATE) { _, _ -> SkyView.Drawn.FAILED }
                        is BlizzardPlayback.Readiness.Ready -> {
                            val m = currentMask()
                            SkyView.Frame(key = movie.serial to m, framesPerSecond = DISPLAY_RATE) { width, height ->
                                BlizzardOverlay.draw(
                                    assets, movie.frames, movie.serial, width, height, movie.width / 2f, movie.height.toFloat(), m,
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

private const val DISPLAY_RATE = 60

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
        assets: AssetManager, frames: BlizzardFrames, serial: Long, width: Int, height: Int, frameWidth: Float,
        frameHeight: Float, mask: Mask,
    ): SkyView.Drawn {
        if (frames.state == BlizzardFrames.State.RELEASED) return SkyView.Drawn.FAILED
        val p = made(assets) ?: return SkyView.Drawn.FAILED
        frames.latch(serial)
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

/** A separate surface lets the compositor present the decoded frames independently of Compose. */
@Composable
internal fun BakedBlizzard(movie: BlizzardPlayback, modifier: Modifier) {
    AndroidExternalSurface(modifier) {
        onSurface { surface, _, _ ->
            movie.attachSurface(surface)
            surface.onDestroyed { movie.detachSurface(surface) }
        }
    }
}

/** The live artwork fades out over the start of the movie and back in over its tail. */
internal fun liveBlizzardBackdropOpacity(seconds: Double): Float =
    (1 - smoothstep(0.04, 0.40, seconds) * (1 - smoothstep(2.84, 3.24, seconds))).toFloat()
