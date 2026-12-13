package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.graphics.BlizzardPlayback
import app.chant.aumnamahshivaya.graphics.BlizzardWeather
import app.chant.aumnamahshivaya.graphics.KailashRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/**
 * How the incoming picture opens and when its light reaches the controls (iOS: ChantChange), `since` seconds into the
 * change, on a screen of `size` (any unit: only its proportions count) from `origin` (fractions of the screen).
 */
internal data class ChantChange(val since: Double, val size: Size, val origin: Offset, val effect: Effect) {
    // TODO: [tokens] The change's choreography is inline, here as in iOS's ChantChange.swift: the effects' durations,
    //  title paces and the snow's title delay (0.43), the feather (0.28), the sky's and stars' ranges, the snow's
    //  arrivals (0.46 + 0.12), blizzardReveal's 1.48…1.86, and ChantSwitch's titleGatheredAt, glowDuration and its
    //  0.12/0.13/0.05 s leads. Move them into aum.json (a `change` block read by AumTuning and iOS's), as the resting
    //  drops' timings already are, so both apps read one set.
    /** How the change sets off: Shiva's picture opening from the crown, or the snow crossing Kailash. */
    enum class Effect(val duration: Double, val titlePace: Double) {
        CROWN(duration = 3.8, titlePace = 1.0),
        SNOW(duration = 3.25, titlePace = 0.46);

        val titleDelay: Double
            get() = when (this) {
                CROWN -> 0.0
                SNOW -> 0.43 * duration
            }
    }

    val progress: Double get() = (since / effect.duration).coerceIn(0.0, 1.0)
    val feather: Double get() = 0.28 * size.height

    private val reach: Double
        get() = hypot(size.width * max(origin.x, 1 - origin.x).toDouble(), size.height * max(origin.y, 1 - origin.y).toDouble()) +
            feather

    /** The crown reveal gathers speed through its middle and eases as it fills the screen. */
    val easedProgress: Double get() = (1 - cos(PI * progress)) / 2
    val radius: Double get() = reach * easedProgress

    val kailashReveal: KailashRenderer.Reveal
        get() {
            val height = max(size.height.toDouble(), 1.0)
            return KailashRenderer.Reveal(
                origin = origin,
                radius = (radius / height).toFloat(),
                feather = (feather / height).toFloat(),
                sky = smoothstep(0.85, 3.35, since).toFloat(),
                stars = smoothstep(1.55, 3.65, since).toFloat(),
            )
        }

    fun time(to: Double): Double = effect.duration * acos(1 - 2 * to.coerceIn(0.0, 1.0)) / PI

    fun arrival(atY: Double): Double {
        val distance = abs(atY - origin.y) * size.height
        return when (effect) {
            Effect.CROWN -> time(to = (distance + feather / 2) / reach)
            Effect.SNOW -> effect.duration * (0.46 + 0.12 * abs(atY - origin.y))
        }
    }
}

/**
 * Aum's picture showing through the snow as it thickens, while it snows (iOS: BlizzardReveal, a plain opacity rectangle
 * as its mask): its alpha follows the movie, read on each of the display's frames; in clear weather, fully shown.
 */
internal fun Modifier.blizzardReveal(playback: BlizzardPlayback?, weather: BlizzardWeather.Weather): Modifier = composed {
    val snowing = weather == BlizzardWeather.Weather.SNOWING
    val frame = frameTime(paused = !snowing, minimumInterval = 1.0 / BlizzardWeather.FRAMES_PER_SECOND)
    graphicsLayer {
        frame.value
        // The storm is at its thickest through this part of the 3.25s clip.
        alpha = if (snowing) smoothstep(1.48, 1.86, playback?.elapsed ?: 0.0).toFloat() else 1f
    }
}
