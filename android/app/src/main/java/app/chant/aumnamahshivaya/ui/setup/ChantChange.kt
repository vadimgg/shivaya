package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.chant.aumnamahshivaya.animation.smoothstep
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
    //  arrivals (0.46 + 0.12), snowBackdropReveal's 1.48…1.86, and ChantSwitch's titleGatheredAt, glowDuration and its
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

/** The incoming rim appears while the snow is at its thickest. */
internal fun snowBackdropReveal(seconds: Double): Float = smoothstep(1.48, 1.86, seconds).toFloat()
