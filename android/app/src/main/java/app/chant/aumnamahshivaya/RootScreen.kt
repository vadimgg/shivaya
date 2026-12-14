package app.chant.aumnamahshivaya

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.chant.aumnamahshivaya.animation.crossfade
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.reminders.ReminderModel
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.Visuals
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.PlaybackClock
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.closing.ClosingScreen
import app.chant.aumnamahshivaya.ui.components.PlainButton
import app.chant.aumnamahshivaya.ui.opening.Intro
import app.chant.aumnamahshivaya.ui.opening.IntroOverlay
import app.chant.aumnamahshivaya.ui.session.SessionScreen
import app.chant.aumnamahshivaya.ui.setup.SetupScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The three screens, cross-fading slowly into one another (the start, the session, the end), each drawing its own sky,
 * as iOS's RootView, each pressed control dimming as iOS's plain buttons do (PlainButton). It reads the session's phase as state, and while a session runs its clock for the session's
 * overlay, at 0.25 s steps (`elapsed`).
 * `intro` is the window's intro (Intro), drawn over the screens until it has opened onto them; the start screen holds
 * its sky and lines for it. `reminders` is the window's daily reminder (ReminderModel), which the start screen shows.
 * Debug: `debugLaunch` reaches the start screen, which calls `debugLaunchShown` once it has followed it, and each
 * session's screen.
 */
@Composable
internal fun RootScreen(
    controls: ChantControls?,
    reminders: ReminderModel,
    intro: Intro?,
    debugLaunch: DebugLaunch?,
    debugLaunchShown: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (controls != null) Screens(controls, reminders, intro, debugLaunch, debugLaunchShown)
        if (intro != null && !intro.isDone) {
            val current by rememberUpdatedState(controls)
            IntroOverlay(intro, screen = { current?.let { introScreen(it.phase.value) } })
        }
    }
}

/** The screens, once the service is connected. */
@Composable
private fun Screens(
    controls: ChantControls,
    reminders: ReminderModel,
    intro: Intro?,
    debugLaunch: DebugLaunch?,
    debugLaunchShown: () -> Unit,
) {
    val phase by controls.phase.collectAsStateWithLifecycle()
    val elapsed = rememberElapsed(controls)
    KeepScreenOn(phase is Phase.Live)

    AnimatedContent(
        targetState = phase,
        transitionSpec = {
            if (initialState.visualsOff || targetState.visualsOff) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                crossfade(screenFade)
            }
        },
        contentKey = { it.screenKind },
        label = "screen",
    ) { shown ->
        CompositionLocalProvider(LocalInk provides InkPalette.of(shown.chant), LocalIndication provides PlainButton) {
            when (shown) {
                is Phase.Setup -> SetupScreen(
                    shown, controls, reminders, intro, debugLaunch, debugLaunchShown,
                    // still while the intro plays over it (its first frame is still drawn: the intro waits for it)
                    skyPlayback = if (phase is Phase.Setup && intro?.holdsSky != true) Playback.PLAYING else Playback.PAUSED,
                )
                is Phase.Closing -> ClosingScreen(shown.result, controls)
                is Phase.Live -> SessionScreen(shown.run, shown, elapsed, controls, debugLaunch)
            }
        }
    }
}

/** The screen beneath the intro as it leaves: a start screen of its chant, or another. */
private fun introScreen(phase: Phase): Intro.Screen =
    if (phase is Phase.Setup) Intro.Screen.Start(phase.plan.chant) else Intro.Screen.Other

/** The screens' cross-fade (iOS: easeInOut over Tokens.Motion.screenFade). */
private val screenFade = easeInOut<Float>(Tokens.Motion.screenFade)

private val Phase.visualsOff: Boolean
    get() = when (this) {
        is Phase.Setup -> visuals == Visuals.Off
        is Phase.Live -> run.visuals == Visuals.Off
        is Phase.Closing -> false
    }

/** The chant a phase shows: the plan's, the run's, or the result's. */
private val Phase.chant: Chant
    get() = when (this) {
        is Phase.Setup -> plan.chant
        is Phase.Closing -> result.chant
        is Phase.Live -> run.chant
    }

/**
 * The session's time for its overlay, in seconds (`ChantControls.elapsed`, the session's own): read every 0.25 s while
 * the recording's clock advances (as iOS's overlay, a TimelineView(.periodic(from: .now, by: 0.25)): the count, the time
 * left and the notice change slowly), and once as it stands while it is paused or not running (the result's seconds
 * while closing, so the outgoing session's count stays put through the cross-fade). The skies and the words read the
 * time in their own frames, and taps as they come.
 */
@Composable
private fun rememberElapsed(controls: ChantControls): State<Double> {
    val elapsed = remember { mutableDoubleStateOf(0.0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(controls, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // the clock is published at each of the player's ticks: only how it runs is followed, and the phase, which
            // decides the time with no clock
            combine(controls.clock, controls.phase) { clock, phase -> Reading.of(clock, phase) }
                .distinctUntilChanged()
                .collectLatest { reading ->
                    when (reading) {
                        is Reading.Still -> elapsed.doubleValue = controls.elapsed
                        Reading.Advancing -> while (true) {
                            elapsed.doubleValue = controls.elapsed
                            delay(OVERLAY_PERIOD_MILLISECONDS)
                        }
                    }
                }
        }
    }
    return elapsed
}

/** How the session's time runs: advancing, or still (paused, or no recording) in a phase. */
private sealed interface Reading {
    data object Advancing : Reading
    data class Still(val clock: PlaybackClock?, val phase: Phase) : Reading

    companion object {
        fun of(clock: PlaybackClock?, phase: Phase): Reading =
            if (clock?.isAdvancing == true) Advancing else Still(clock, phase)
    }
}

/** How often the session's overlay reads the time (iOS: its TimelineView's period, 0.25 s). */
private const val OVERLAY_PERIOD_MILLISECONDS = 250L

/** Keeps the screen on while `on`: from Begin until the run ends. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}
