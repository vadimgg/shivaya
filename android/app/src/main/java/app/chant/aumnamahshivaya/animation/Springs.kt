package app.chant.aumnamahshivaya.animation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import kotlin.math.PI

// SwiftUI's animations in Compose, in one place, so the screens move as iOS's: its springs (by duration and bounce),
// its eased curves, and a delay for a spring, which Compose's own springs can't take.

/**
 * SwiftUI's `.spring(duration:bounce:)`: a spring settling in about `duration` seconds, overshooting more as `bounce`
 * (0 … 1) grows: its damping ratio is 1 − bounce, its stiffness (2π / duration)².
 */
internal fun <T> spring(duration: Double, bounce: Double): SpringSpec<T> {
    val stiffness = (2 * PI / duration).let { it * it }
    return SpringSpec(dampingRatio = (1 - bounce).toFloat(), stiffness = stiffness.toFloat())
}

/** SwiftUI's `.smooth(duration:)`: a spring that settles without overshooting. */
internal fun <T> smooth(duration: Double): SpringSpec<T> = spring(duration, 0.0)

/** SwiftUI's `.easeInOut(duration:)`, after `delay` seconds. */
internal fun <T> easeInOut(duration: Double, delay: Double = 0.0): TweenSpec<T> = tween(duration, delay, EaseInOut)

/** SwiftUI's `.easeIn(duration:)`, after `delay` seconds. */
internal fun <T> easeIn(duration: Double, delay: Double = 0.0): TweenSpec<T> = tween(duration, delay, EaseIn)

/** SwiftUI's `.easeOut(duration:)`, after `delay` seconds. */
internal fun <T> easeOut(duration: Double, delay: Double = 0.0): TweenSpec<T> = tween(duration, delay, EaseOut)

/** SwiftUI's `.linear(duration:)` (and a keyframe's LinearKeyframe), after `delay` seconds. */
internal fun <T> linear(duration: Double, delay: Double = 0.0): TweenSpec<T> = tween(duration, delay, LinearEasing)

/**
 * `spec` after `seconds` (SwiftUI's `.delay`): it holds where it starts for the delay, then runs. Compose delays its
 * tweens but not its springs; this delays either.
 */
internal fun <T> delayed(spec: FiniteAnimationSpec<T>, seconds: Double): FiniteAnimationSpec<T> =
    if (seconds <= 0) spec else Delayed(spec, (seconds * 1e9).toLong())

/** A cross-fade in `spec` (iOS: the opacity transition): the new content fades in as the old fades out. */
internal fun crossfade(spec: FiniteAnimationSpec<Float>): ContentTransform = fadeIn(spec) togetherWith fadeOut(spec)

/** iOS's easeInOut curve (also the splash's, as a TimeInterpolator: Opening). */
internal val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val EaseIn: Easing = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

private fun <T> tween(duration: Double, delay: Double, easing: Easing): TweenSpec<T> =
    TweenSpec((duration * 1_000).toInt(), (delay * 1_000).toInt(), easing)

private class Delayed<T>(private val spec: FiniteAnimationSpec<T>, private val delayNanos: Long) :
    FiniteAnimationSpec<T> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<T, V>): VectorizedFiniteAnimationSpec<V> =
        DelayedVectorized(spec.vectorize(converter), delayNanos)

    override fun equals(other: Any?): Boolean =
        other is Delayed<*> && other.spec == spec && other.delayNanos == delayNanos

    override fun hashCode(): Int = 31 * spec.hashCode() + delayNanos.hashCode()
}

private class DelayedVectorized<V : AnimationVector>(
    private val spec: VectorizedFiniteAnimationSpec<V>,
    private val delayNanos: Long,
) : VectorizedFiniteAnimationSpec<V> {
    override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        if (playTimeNanos < delayNanos) initialValue
        else spec.getValueFromNanos(playTimeNanos - delayNanos, initialValue, targetValue, initialVelocity)

    override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        if (playTimeNanos < delayNanos) initialVelocity
        else spec.getVelocityFromNanos(playTimeNanos - delayNanos, initialValue, targetValue, initialVelocity)

    override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
        delayNanos + spec.getDurationNanos(initialValue, targetValue, initialVelocity)
}
