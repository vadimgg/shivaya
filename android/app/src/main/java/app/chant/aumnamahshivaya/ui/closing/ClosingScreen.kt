package app.chant.aumnamahshivaya.ui.closing

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashLight
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.ShivaBackdrop
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.AfterChant
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.Hours
import app.chant.aumnamahshivaya.theme.clock
import app.chant.aumnamahshivaya.theme.formatMinutes
import app.chant.aumnamahshivaya.theme.spokenDuration
import app.chant.aumnamahshivaya.ui.components.CapsuleButton
import app.chant.aumnamahshivaya.ui.components.GlowingText
import kotlinx.coroutines.delay

private typealias Style = Tokens.Typography.Closing
private typealias Emphasis = Tokens.Emphasis.Closing
private typealias Metrics = Tokens.Layout.Closing

/**
 * The end (iOS: ClosingView): the linga at rest after the chant, only its golden rim in the darkness (no drops now), or
 * Shiva's picture beneath a veil, as full of light as the chant left it; the count and the time, "Shanti", and Return.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClosingScreen(result: ChantSession.Result, controls: ChantControls) {
    val ink = LocalInk.current
    val bottomInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeight = maxHeight
        when (result.chant) {
            Chant.AUM_NAMAH_SHIVAYA -> {
                val timings = AumTuning.current(LocalContext.current.assets)?.timings
                val shownAt = remember { frameSeconds() }
                if (timings != null) KindleSky(resolution = SkyView.Resolution.ARTWORK) {
                    KindleLight.resting(timings, frameSeconds() - shownAt, drops = false)
                }
            }
            Chant.SHIVA_SHIVA -> {
                val kailash by controls.kailash.collectAsState()
                ShivaBackdrop({ Tokens.Color.Veil.closingShiva.toFloat() }) {
                    MeditationSky.State(light = kailash?.light(at = result.seconds) ?: KailashLight())
                }
            }
        }

        Column(
            Modifier.fillMaxSize().padding(bottom = bottomInset + Metrics.returnBottom.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // beneath the linga's word line; beneath Shiva, on the rock, not over him
            val top = if (result.chant == Chant.AUM_NAMAH_SHIVAYA) Stage.Closing.aumTop else Stage.Closing.shivaTop
            Spacer(Modifier.height(Stage.y(top, fullHeight)))
            GlowingText(
                "${result.count}", Ink.style(Style.count).copy(brush = ink.lightToAccent),
                glow = ink.accent(Tokens.Emphasis.glow), radius = 16.0,
            )
            InkText(
                "${Chant.roundUnit(result.count)} · ${formatMinutes(result.seconds)}", Tokens.Typography.soft,
                ink.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()), Modifier.padding(top = Metrics.summaryTop.dp),
            )
            InkText(
                "SHANTI  ·  SHANTI  ·  SHANTI", Tokens.Typography.wide, ink.accent(Emphasis.shanti),
                Modifier.padding(top = Metrics.shantiTop.dp),
            )
            InkText(
                "शान्तिः शान्तिः शान्तिः", Tokens.Typography.devanagari, ink.accent(Emphasis.shantiDevanagari),
                Modifier.padding(top = Metrics.devanagariTop.dp),
            )
            Spacer(Modifier.weight(1f).heightIn(min = Metrics.spacerMin.dp))
            if (controls.afterChant == AfterChant.MEDITATION_TIMER) {
                MeditationTimer(result, Modifier.padding(bottom = Metrics.timerBottom.dp))
            }
            CapsuleButton(
                "RETURN",
                onClick = controls::returnHome,
                style = Tokens.Typography.button,
                vertical = Metrics.returnVertical,
                horizontal = Metrics.returnHorizontal,
                emphasis = Tokens.Emphasis.Accent.secondary,
                lineWidth = 0.7,
            )
        }
    }
}

/**
 * The time since the chant finished, counting up each second: one quiet line, beneath the count rather than competing
 * with it.
 */
@Composable
private fun MeditationTimer(result: ChantSession.Result, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    val since = result.finishedAt
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // it ticks only while the screen is in front, as iOS's TimelineView stops with the app
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(since, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000 - (now - since).mod(1_000L))
            }
        }
    }
    val seconds = ((now - since) / 1_000).coerceAtLeast(0)
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = "Meditation time"
            stateDescription = spokenDuration(seconds)
        },
        horizontalArrangement = Arrangement.spacedBy(Metrics.timerSpacing.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BasicText(
            clock(seconds, Hours.ALWAYS),
            Modifier.alignByBaseline(),
            Ink.style(Tokens.Typography.smallNumber).copy(
                color = ink.light.copy(alpha = Tokens.Emphasis.Text.bright.toFloat()), fontFeatureSettings = "tnum",
            ),
        )
        InkText(
            "in meditation", Tokens.Typography.soft, ink.light.copy(alpha = Tokens.Emphasis.Text.quiet.toFloat()),
            Modifier.alignByBaseline(),
        )
    }
}
