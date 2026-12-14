package app.chant.aumnamahshivaya.ui.session

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalAccessibilityManager
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionDisplay.Mode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The session screen's controls after a tap (iOS: SessionView's `@State controls`, and its timer): hidden, or shown
 * until a moment (`now`, in nanoseconds; each touch sets it `shownFor` milliseconds on; they stay while paused), and
 * what a tap on the screen does. Its taps read where the session stands as they come (`playback`, the latest), and the
 * session's time and display then, not as they stood when the screen was composed.
 */
@Stable
internal class SessionControlsState(
    private val controls: ChantControls,
    private val playback: State<Playback>,
    private val shownFor: Long,
    /** The clock the controls' time is kept on, in nanoseconds (tests give their own). */
    private val now: () -> Long = System::nanoTime,
) {
    /** Hidden, or shown until a moment (`now`). */
    private sealed interface Shown {
        data object Hidden : Shown
        data class Until(val at: Long) : Shown
    }

    private var shown: Shown by mutableStateOf(Shown.Hidden)

    /** Whether they show: what reads it is composed again only as they come and go, not as a touch keeps them. */
    private val showing = derivedStateOf { shown != Shown.Hidden }

    val isShown: Boolean get() = showing.value

    /** Shows the controls for a few seconds more. */
    fun show() {
        shown = Shown.Until(now() + shownFor * 1_000_000)
    }

    fun hide() {
        shown = Shown.Hidden
    }

    fun toggle() {
        if (isShown) hide() else show()
    }

    /** Debug: shows them for as long as the screen lasts (DebugLaunch's `controls`). */
    fun showForGood() {
        shown = Shown.Until(Long.MAX_VALUE)
    }

    /**
     * A tap while it plays: dimmed, it brightens again; while the visuals settle, it keeps them; otherwise it shows or
     * hides the controls.
     */
    fun tap() {
        if (playback.value != Playback.PLAYING) return
        val display = controls.display(at = controls.elapsed)
        if (display.mode == Mode.DIMMED) {
            controls.choose(Mode.STILLNESS)
            return
        }
        if (display.notice == SessionDisplay.Notice.SETTLING) controls.choose(Mode.VISUALS) else toggle()
    }

    /**
     * Hides the controls once their time is up, unless the chant is paused, for as long as it runs. A touch since sets a
     * new time, which starts the wait again.
     */
    suspend fun hideWhenDue() {
        snapshotFlow { shown }.collectLatest { shown ->
            val until = (shown as? Shown.Until)?.at ?: return@collectLatest
            delay(((until - now()) / 1_000_000).coerceIn(0, 86_400_000))
            if (playback.value == Playback.PLAYING) hide()
        }
    }
}

/**
 * The session screen's controls, for `controls`'s session as it stands (`playback`). With TalkBack on, they stay as long
 * as it recommends for a screen of controls, to be moved through.
 */
@Composable
internal fun rememberSessionControlsState(controls: ChantControls, playback: Playback): SessionControlsState {
    val current = rememberUpdatedState(playback)
    val accessibility = LocalAccessibilityManager.current
    return remember(controls, accessibility) {
        val seconds = (Motion.controlsShown * 1_000).toLong()
        val shownFor = accessibility?.calculateRecommendedTimeoutMillis(
            seconds, containsIcons = true, containsText = true, containsControls = true,
        ) ?: seconds
        SessionControlsState(controls, current, shownFor)
    }
}
