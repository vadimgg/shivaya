package app.chant.aumnamahshivaya.ui.components

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Dp
import app.chant.aumnamahshivaya.animation.spring
import app.chant.aumnamahshivaya.theme.ReelShape
import app.chant.aumnamahshivaya.theme.Tokens
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * A reel of values, as a slot machine's: the value at the reel's position stands large in the middle, the others
 * smaller and fainter the farther they are. Offsets are in places: 0.4 is a value 40% of the way to the next place
 * (below on the count panel's reel and its dials, to the right on the start screen's wheel). Its shape is the theme's
 * (Tokens.Layout: `wheelReel`, `reel`, `dialReel`; Reel.wheel, Reel.panel, Reel.dial), so the wheel and the panel turn alike. Distances are in dp.
 */
internal class Reel(shape: ReelShape) {
    /** From the middle to the next place, and between the places beyond. */
    val nearGap = shape.nearGap
    val gap = shape.gap

    /** The next value's size against the middle one's; each place beyond, `shrinking` smaller, to 0.8 of it. */
    private val smaller = shape.smaller
    private val shrinking = shape.shrinking

    /** The next value's brightness, how much each place beyond loses, and the least it keeps. */
    private val near = shape.near
    private val fading = shape.fading
    private val least = shape.least

    /** Where a value `offset` places from the middle stands, along the reel (dp; negative above, or to the left). */
    fun position(offset: Double): Double {
        val d = abs(offset)
        val distance = if (d <= 1) nearGap * d else nearGap + gap * (d - 1)
        return if (offset < 0) -distance else distance
    }

    /** How many places a value moves for its centre to travel `distance` dp from the middle (`position` turned around). */
    fun places(distance: Double): Double {
        val d = abs(distance)
        val places = if (d <= nearGap) d / nearGap else 1 + (d - nearGap) / gap
        return if (distance < 0) -places else places
    }

    fun scale(offset: Double): Double {
        val d = abs(offset)
        return if (d <= 1) 1 - (1 - smaller) * d else max(smaller - shrinking * (d - 1), smaller * 0.8)
    }

    fun opacity(offset: Double): Double {
        val d = abs(offset)
        return if (d <= 1) 1 - (1 - near) * d else max(near - fading * (d - 1), least)
    }

    companion object {
        /** The count panel's reel of counts. */
        val panel = Reel(Tokens.Layout.CountPanel.reel)

        /** The start screen's wheel of values. */
        val wheel = Reel(Tokens.Layout.Setup.wheelReel)

        /** The count panel's digit dials. */
        val dial = Reel(Tokens.Layout.CountPanel.dialReel)

        /** A count gliding into the middle, or the list closing up after one is taken off. */
        fun <T> glide(): FiniteAnimationSpec<T> = spring(Tokens.Motion.CountPanel.glide, Tokens.Motion.CountPanel.glideBounce)
    }
}

/** A swipe along a reel: where the reel stood as the finger came down (places), and how far the finger has gone since (dp). */
internal data class ReelSwipe(val from: Double, val distance: Double = 0.0) {
    /** Where the reel stands under the finger (places). */
    fun position(reel: Reel): Double = from - reel.places(distance)
}

/**
 * How far a swipe's momentum carries it beyond where the finger lets go: its speed for this long (s). iOS takes
 * SwiftUI's predicted end translation; this gives a fling about the same few places.
 */
private const val MOMENTUM = 0.25

/** A touch on the reel: pressed, not yet past the slop, or dragging it. */
private enum class Touch { PRESSED, DRAGGING }

/**
 * The drag that turns a reel (iOS: `Reel.drag`): up and down (the count panel's reel, its dials), or side to side (the
 * start screen's wheel). It follows the finger in `swipe`, begun once the finger has moved `minimumDistance` mostly
 * along the reel, where `start` says the reel stands (or not at all, while `start` gives null), and reports the place
 * under the finger as it goes (`moved`) and, on letting go, where the swipe's momentum carries it (`ended`; the caller
 * settles the reel and ends the swipe).
 */
internal fun Modifier.reelDrag(
    reel: Reel,
    swipe: MutableState<ReelSwipe?>,
    minimumDistance: Dp,
    orientation: Orientation = Orientation.Vertical,
    start: () -> Double?,
    moved: (Double) -> Unit,
    ended: (Double) -> Unit,
): Modifier = composed {
    val currentStart by rememberUpdatedState(start)
    val currentMoved by rememberUpdatedState(moved)
    val currentEnded by rememberUpdatedState(ended)
    pointerInput(reel, orientation, minimumDistance) {
        val vertical = orientation == Orientation.Vertical
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(down)
            var touch = Touch.PRESSED
            var along = 0f
            var across = 0f
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) {
                    // let go (or the touch was lost): where the swipe's speed carries it
                    val current = swipe.value
                    if (touch == Touch.DRAGGING && current != null) {
                        if (change != null) tracker.addPointerInputChange(change)
                        val velocity = tracker.calculateVelocity().let { if (vertical) it.y else it.x }
                        val carried = (along + velocity * MOMENTUM) / density
                        currentEnded(current.from - reel.places(carried.toDouble()))
                    }
                    break
                }
                tracker.addPointerInputChange(change)
                val step = change.positionChange()
                along += if (vertical) step.y else step.x
                across += if (vertical) step.x else step.y
                if (touch == Touch.PRESSED) {
                    if (change.isConsumed) break                       // something within took it
                    if (hypot(along, across) < minimumDistance.toPx()) continue
                    if (abs(across) > abs(along)) break               // across the reel: not this drag
                    touch = Touch.DRAGGING
                }
                if (swipe.value == null) swipe.value = currentStart()?.let { ReelSwipe(it) } ?: continue
                change.consume()
                val turned = swipe.value?.copy(distance = (along / density).toDouble()) ?: continue
                swipe.value = turned
                currentMoved(turned.position(reel))
            }
        }
    }
}
