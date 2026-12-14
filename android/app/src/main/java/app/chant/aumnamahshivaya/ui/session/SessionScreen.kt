package app.chant.aumnamahshivaya.ui.session

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionDisplay.Mode
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import kotlinx.coroutines.delay

internal typealias Style = Tokens.Typography.Session
internal typealias Emphasis = Tokens.Emphasis.Session
internal typealias Metrics = Tokens.Layout.Session
internal typealias Motion = Tokens.Motion.Session

internal fun sessionFade(animated: Boolean, duration: Double = Motion.fade) =
    if (animated) easeInOut<Float>(duration) else snap<Float>()

/**
 * The controls after a tap: hidden, or shown until a moment (`System.nanoTime`; each touch sets it a few seconds on;
 * they stay while paused).
 */
private sealed interface Controls {
    data object Hidden : Controls
    data class Shown(val until: Long) : Controls
}

/**
 * The session (iOS: SessionView): the painting and the sung words, the count beneath, and after a tap the controls. Its
 * overlay (the count, the time left, the notice) reads the session's time at 0.25 s steps (`elapsed`) and samples the
 * display at it; the sky and the words read them in their own frames, and a tap as it comes.
 * Debug: `debugLaunch`'s `controls` shows the controls for as long as the screen lasts, and `dim` dims 1 s after it
 * appears, or after a launch reaches it.
 */
@Composable
internal fun SessionScreen(
    run: ChantSession.Run,
    phase: Phase,
    elapsed: State<Double>,
    controls: ChantControls,
    debugLaunch: DebugLaunch?,
) {
    val playback = phase.playback
    var shownControls by remember { mutableStateOf<Controls>(Controls.Hidden) }
    val controlsShown = shownControls != Controls.Hidden
    // the screen's taps read where it stands as they come, not as it stood when they were set up
    val currentPlayback by rememberUpdatedState(playback)

    // with TalkBack on, the controls stay as long as it recommends for a screen of controls, to be moved through
    val accessibility = LocalAccessibilityManager.current
    val shownFor = remember(accessibility) {
        val seconds = (Motion.controlsShown * 1_000).toLong()
        accessibility?.calculateRecommendedTimeoutMillis(seconds, containsIcons = true, containsText = true, containsControls = true)
            ?: seconds
    }

    /** Shows the controls for a few seconds more. */
    fun showControls() {
        shownControls = Controls.Shown(System.nanoTime() + shownFor * 1_000_000)
    }

    fun toggleControls() {
        if (shownControls != Controls.Hidden) shownControls = Controls.Hidden else showControls()
    }

    // A tap while it plays: dimmed, it brightens again; while the visuals settle, it keeps them; otherwise it shows or
    // hides the controls.
    fun tap() {
        if (currentPlayback != Playback.PLAYING) return
        val display = controls.display(at = controls.elapsed)
        if (display.mode == Mode.DIMMED) {
            controls.choose(Mode.STILLNESS)
            return
        }
        if (display.notice == SessionDisplay.Notice.SETTLING) controls.choose(Mode.VISUALS) else toggleControls()
    }

    // The controls go once their time is up, unless the chant is paused. A touch since sets a new time, which restarts
    // this.
    LaunchedEffect(shownControls) {
        val until = (shownControls as? Controls.Shown)?.until ?: return@LaunchedEffect
        delay(((until - System.nanoTime()) / 1_000_000).coerceIn(0, 86_400_000))
        if (currentPlayback == Playback.PLAYING) shownControls = Controls.Hidden
    }

    // Debug: `controls` shows them, `dim` dims a second after the screen appears, or after the launch reaches it
    LaunchedEffect(debugLaunch) {
        val launch = debugLaunch ?: return@LaunchedEffect
        if (launch.has(DebugLaunch.Flag.CONTROLS)) shownControls = Controls.Shown(Long.MAX_VALUE)
        if (launch.has(DebugLaunch.Flag.DIM)) {
            delay(1_000)
            controls.choose(Mode.DIMMED)
        }
    }

    // read here only as it changes, so the screen around the overlay isn't composed again at each of its steps
    val mode by remember(controls, elapsed) { derivedStateOf { controls.display(at = elapsed.value).mode } }
    val picture by remember(controls, elapsed) { derivedStateOf { controls.display(at = elapsed.value).picture } }
    val animated = picture == SessionDisplay.Picture.CHANT
    val transport = updateTransition(playback, label = "playback")
    val veil by transport.animateFloat(transitionSpec = { sessionFade(animated) }, label = "veil") {
        if (it == Playback.PAUSED) Tokens.Color.Veil.paused.toFloat() else 0f
    }

    // TalkBack's way to the screen's tap, so the hidden controls (and with them Pause and End & Return) can be reached
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onTapGesture(::tap)
            .then(
                if (playback != Playback.PLAYING) Modifier
                else Modifier.semantics { onClick(if (controlsShown) "Hide controls" else "Show controls") { tap(); true } },
            ),
    ) {
        Sky(run, playback, mode, picture, controls)
        val lyricSample = {
            val now = controls.elapsed
            val display = controls.display(at = now)
            LyricSample(now, display.dim, animated = display.mode == Mode.VISUALS)
        }
        when (run.chant) {
            Chant.AUM_NAMAH_SHIVAYA -> AumLyrics(run.timeline, playback, lyricSample)
            Chant.SHIVA_SHIVA -> ShivaLyrics(run.timeline, playback, lyricSample)
        }

        // paused: the painting holds still where it was, a little dimmed
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }.background(Color.Black))

        Overlay(
            run, phase, elapsed, controls, mode, animated, controlsShown, transport, maxWidth, maxHeight,
            showControls = ::showControls, hideControls = { shownControls = Controls.Hidden }, tap = ::tap,
        )
    }
}
