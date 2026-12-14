package app.chant.aumnamahshivaya.ui.session

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.PlaybackFailure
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
import app.chant.aumnamahshivaya.ui.components.position

/**
 * Over the sky (iOS: the overlay's TimelineView): while it plays or is paused, the count and its controls at the bottom,
 * and the settling notice. It reads the session's time at its 0.25 s steps (`elapsed`), not at the display's rate.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun Overlay(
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
