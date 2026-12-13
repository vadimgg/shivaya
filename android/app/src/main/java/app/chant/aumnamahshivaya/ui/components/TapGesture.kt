package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** The least size a control takes taps over, each way, as iOS's 44 points. */
internal val MIN_TAP = 44.dp

/**
 * A tap, as SwiftUI's `onTapGesture`: the finger comes down and lifts without travelling further than a touch's slop.
 * Compose's own tap detection still fires after the finger has wandered, so a swipe that turns nothing would count as a
 * tap.
 */
internal fun Modifier.onTapGesture(action: () -> Unit): Modifier = composed {
    val currentAction by rememberUpdatedState(action)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (change.isConsumed) return@awaitEachGesture
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                if (!change.pressed) {
                    change.consume()
                    currentAction()
                    return@awaitEachGesture
                }
            }
        }
    }
}
