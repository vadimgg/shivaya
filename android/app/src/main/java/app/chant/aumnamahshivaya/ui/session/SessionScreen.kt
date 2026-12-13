package app.chant.aumnamahshivaya.ui.session

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.DebugLaunch
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashLight
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.ShivaBackdrop
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.playback.PlaybackFailure
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionDisplay.Mode
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.formatMinutes
import app.chant.aumnamahshivaya.ui.components.CapsuleButton
import app.chant.aumnamahshivaya.ui.components.ChantIcon
import app.chant.aumnamahshivaya.ui.components.CircleOfLight
import app.chant.aumnamahshivaya.ui.components.CountLabel
import app.chant.aumnamahshivaya.ui.components.WordButton
import app.chant.aumnamahshivaya.ui.components.WordDot
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import app.chant.aumnamahshivaya.ui.components.position
import kotlinx.coroutines.delay

private typealias Style = Tokens.Typography.Session
private typealias Emphasis = Tokens.Emphasis.Session
private typealias Metrics = Tokens.Layout.Session
private typealias Motion = Tokens.Motion.Session

private fun sessionFade(animated: Boolean, duration: Double = Motion.fade) =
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
    val ink = LocalInk.current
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

/**
 * Over the sky (iOS: the overlay's TimelineView): while it plays or is paused, the count and its controls at the bottom,
 * and the settling notice. It reads the session's time at its 0.25 s steps (`elapsed`), not at the display's rate.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun Overlay(
    run: ChantSession.Run,
    phase: Phase,
    elapsed: State<Double>,
    controls: ChantControls,
    mode: Mode,
    animated: Boolean,
    controlsShown: Boolean,
    transport: Transition<Playback>,
    width: Dp,
    height: Dp,
    showControls: () -> Unit,
    hideControls: () -> Unit,
    tap: () -> Unit,
) {
    val ink = LocalInk.current
    val density = LocalDensity.current
    val playback = phase.playback
    val settling by remember(controls) {
        derivedStateOf { controls.display(at = elapsed.value).notice == SessionDisplay.Notice.SETTLING }
    }
    val notice = playback == Playback.PLAYING && settling
    // its fade read only as it is drawn, so the overlay isn't composed again at each of its frames
    val noticeShown = remember { Animatable(0f) }
    LaunchedEffect(notice, animated) { noticeShown.animateTo(if (notice) 1f else 0f, sessionFade(animated)) }
    val bottomInset = Stage.bottomInset()

    transport.Crossfade(Modifier.fillMaxSize(), animationSpec = sessionFade(animated)) { shown ->
        Box(
            Modifier.fillMaxSize().padding(bottom = bottomInset + Metrics.bottom.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            when (shown) {
                Playback.PAUSED -> {
                    InkText(
                        "PAUSED", Style.paused, ink.accent(Tokens.Emphasis.Accent.secondary),
                        Modifier.position {
                            with(density) { Offset(width.toPx() / 2, Stage.y(Metrics.pausedTitleY, height).toPx()) }
                        },
                    )
                    Paused(run, elapsed, (phase as? Phase.Paused)?.failure, controls, showControls, animated)
                }
                Playback.PLAYING -> Playing(run, elapsed, mode, animated, controls, controlsShown, showControls, hideControls, tap)
            }
        }
    }
    if (notice || noticeShown.isRunning) {
        InkText(
            "settling into stillness  ·  tap to keep the visuals", Tokens.Typography.caption,
            ink.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()),
            Modifier
                .position { with(density) { Offset(width.toPx() / 2, Stage.y(Stage.sessionNoticeY, height).toPx()) } }
                .graphicsLayer { alpha = noticeShown.value },
        )
    }
}

/**
 * While it plays: the count and time left stay visible. After a tap, pause in the middle and the choices
 * beneath it: stillness, or in stillness the visuals and dimming. Dimmed, all of it fades nearly away. Hidden, the
 * controls take no taps of their own: a tap where they stand is the screen's (`tap`). Only the count and the time left
 * read the time (`elapsed`).
 */
@Composable
private fun Playing(
    run: ChantSession.Run,
    elapsed: State<Double>,
    mode: Mode,
    animated: Boolean,
    controls: ChantControls,
    controlsShown: Boolean,
    showControls: () -> Unit,
    hideControls: () -> Unit,
    tap: () -> Unit,
) {
    val still = mode != Mode.VISUALS
    val dimmed by animateFloatAsState(
        if (mode == Mode.DIMMED) Emphasis.dimmedControls.toFloat() else 1f,
        sessionFade(animated, SessionDisplay.dimFade), label = "dimmed",
    )
    val shown by animateFloatAsState(if (controlsShown) 1f else 0f, sessionFade(animated), label = "controls")
    fun whenShown(action: () -> Unit): () -> Unit = { if (controlsShown) action() else tap() }

    Column(Modifier.graphicsLayer { alpha = dimmed }, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .graphicsLayer { alpha = shown }
                .then(if (controlsShown) Modifier else Modifier.clearAndSetSemantics {})
                .padding(bottom = Metrics.controlsBottom.dp),
            verticalArrangement = Arrangement.spacedBy(Metrics.controlsSpacing.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RoundButton(ChantIcon.Symbol.PAUSE, Metrics.pauseSize, whenShown { controls.pause(run.id) })
            AnimatedContent(
                still,
                transitionSpec = { fadeIn(sessionFade(animated)) togetherWith fadeOut(sessionFade(animated)) },
                contentAlignment = Alignment.Center,
                label = "choices",
            ) { still ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Metrics.wordSpacing.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WordButton(
                        if (still) "VISUALS" else "STILLNESS",
                        whenShown {
                            controls.choose(if (still) Mode.VISUALS else Mode.STILLNESS)
                            showControls()
                        },
                    )
                    if (still) {
                        WordDot()
                        WordButton(
                            "DIM",
                            whenShown {
                                controls.choose(Mode.DIMMED)
                                hideControls()
                            },
                        )
                    }
                }
            }
        }
        Count(run, elapsed, animated)
        TimeLeft(run, elapsed)
    }
}

/** The count so far, and the plan's total (CountLabel), composed again only as the count grows. */
@Composable
private fun Count(run: ChantSession.Run, elapsed: State<Double>, animated: Boolean, modifier: Modifier = Modifier) {
    val recited by remember(run) { derivedStateOf { run.recited(at = elapsed.value) } }
    CountLabel(recited, run.limit?.count, modifier, animated = animated)
}

/** Beneath the count: the time left, or that it plays on; composed again only as its words change. */
@Composable
private fun TimeLeft(run: ChantSession.Run, elapsed: State<Double>) {
    val words by remember(run) {
        derivedStateOf {
            run.limit?.let { formatMinutes((it.endTime - elapsed.value).coerceAtLeast(0.0)) + " remaining" } ?: "looping"
        }
    }
    InkText(
        words, Tokens.Typography.soft, LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()),
        Modifier.padding(top = Metrics.timeLeftTop.dp),
    )
}

/**
 * Paused: resume, or end the session and go back to the start; where the chant stands, as while it plays; and why it
 * couldn't resume, if it just failed to (iOS's alert; Android shows it beneath the button, as the start screen does).
 */
@Composable
private fun Paused(
    run: ChantSession.Run,
    elapsed: State<Double>,
    failure: PlaybackFailure?,
    controls: ChantControls,
    showControls: () -> Unit,
    animated: Boolean,
) {
    val ink = LocalInk.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundButton(
            ChantIcon.Symbol.PLAY, Metrics.playSize,
            onClick = {
                controls.resume(run.id)
                showControls()
            },
        )
        Count(run, elapsed, animated, Modifier.padding(top = Metrics.countTop.dp))
        TimeLeft(run, elapsed)
        CapsuleButton(
            "END & RETURN",
            onClick = { controls.stop(run.id) },
            Modifier.padding(top = Metrics.endTop.dp),
            style = Tokens.Typography.wide,
            vertical = Metrics.endVertical,
            horizontal = Metrics.endHorizontal,
            emphasis = Tokens.Emphasis.Accent.secondary,
            lineWidth = 0.6,
        )
        if (failure != null) {
            InkText(
                failure.message, Tokens.Typography.caption,
                ink.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()), Modifier.padding(top = Metrics.timeLeftTop.dp),
            )
        }
    }
}

/** The session's pause and play: a circle of light with its symbol (CircleOfLight). */
@Composable
private fun RoundButton(symbol: ChantIcon.Symbol, size: Double, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CircleOfLight(
        symbol, size.dp, LocalInk.current.accent, CircleOfLight.Look.session,
        modifier
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (symbol == ChantIcon.Symbol.PLAY) "Resume" else "Pause" },
    )
}

/**
 * Aum Namah Shivaya's painting, its light following the voice; or Shiva Shiva's picture: Kailash beneath the Milky Way,
 * its storm following the chant, and with each "Shiva … Shiva" more of the sky about it; held still while paused and in
 * stillness; dimmed beneath a veil. While the visuals have been off from the start, each shows its opening picture.
 */
@Composable
private fun Sky(run: ChantSession.Run, playback: Playback, mode: Mode, picture: SessionDisplay.Picture, controls: ChantControls) {
    when (run.chant) {
        Chant.AUM_NAMAH_SHIVAYA -> {
            val timings = AumTuning.current(LocalContext.current.assets)?.timings ?: return
            // Give the full painting a 33 ms frame budget, keeping the chant's clock independent of drawing.
            KindleSky(playback, resolution = SkyView.Resolution.ARTWORK_1080, maxFramesPerSecond = 30) {
                val t = controls.elapsed
                val display = controls.display(at = t)
                if (display.mode != Mode.VISUALS && display.stillness >= 1.0) {
                    return@KindleSky KindleLight.held(timings, run.timeline, t, display.dim).copy(words = KindleLight.noWords)
                }
                // the opening picture only once fully still: waking, it follows the chant
                val picture = if (display.picture == SessionDisplay.Picture.CHANT || display.stillness < 1) {
                    KindleLight.Picture.CHANT
                } else {
                    KindleLight.Picture.OPENING
                }
                val level = if (picture == KindleLight.Picture.CHANT && display.stillness < 1) controls.sampleLevel() else 0.0
                KindleLight(timings, run.timeline, t, level, quiet = display.stillness, dim = display.dim, picture = picture,
                    showWords = false)
            }
        }
        Chant.SHIVA_SHIVA -> {
            // read as the veil is drawn, so the dim fade composes nothing
            val veil = animateFloatAsState(
                if (mode == Mode.DIMMED) Tokens.Color.Veil.shivaDimmed.toFloat() else 0f,
                sessionFade(picture == SessionDisplay.Picture.CHANT, SessionDisplay.dimFade),
                label = "shivaVeil",
            )
            val opening = picture == SessionDisplay.Picture.OPENING
            ShivaBackdrop(
                { veil.value },
                framesPerSecond = if (mode == Mode.VISUALS) 60 else 30,
                storm = if (opening) ShivaBackdrop.Storm.PAINTED else ShivaBackdrop.Storm.BAKED,
                playback = if (opening) Playback.PAUSED else Playback.PLAYING,
                resolution = SkyView.Resolution.ARTWORK_1080,
            ) {
                val t = controls.elapsed
                val display = controls.display(at = t)
                val artworkTime = if (display.picture == SessionDisplay.Picture.OPENING) 0.0 else t
                val light = controls.kailash.value?.light(at = artworkTime, stormAmount = 1 - display.stillness)
                    ?: KailashLight()
                MeditationSky.State(life = if (playback == Playback.PAUSED) 0.0 else 1 - display.stillness, light = light)
            }
        }
    }
}
