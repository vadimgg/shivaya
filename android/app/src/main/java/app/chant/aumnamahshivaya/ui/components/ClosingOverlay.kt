package app.chant.aumnamahshivaya.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * An overlay over the start screen that stays while it closes, its lines going one after another, and is let go a
 * moment later (`closingTime`): Settings, the count panel (iOS: ClosingOverlay). Kotlin has no static members in an
 * interface, so `gone` and `closingTime` are the instances'.
 */
internal interface ClosingOverlay<Overlay : ClosingOverlay<Overlay>> {
    val isClosing: Boolean

    /** Let go: nothing is drawn. */
    val gone: Overlay

    /** From closing until its lines have gone, in seconds. */
    val closingTime: Double
}

/**
 * Lets `overlay` go once it has closed, setting it `gone` (iOS: `lettingGo`). Reopening it first changes it, which
 * cancels the wait.
 */
@Composable
internal fun <Overlay : ClosingOverlay<Overlay>> LettingGo(overlay: Overlay, set: (Overlay) -> Unit) {
    val currentSet by rememberUpdatedState(set)
    LaunchedEffect(overlay) {
        if (!overlay.isClosing) return@LaunchedEffect
        delay(overlay.closingTime.seconds)
        currentSet(overlay.gone)
    }
}
