package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.components.dissolve
import app.chant.aumnamahshivaya.ui.components.onLettering
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.opening.Intro
import app.chant.aumnamahshivaya.ui.opening.IntroLine
import app.chant.aumnamahshivaya.ui.settings.settingsAway
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel
import app.chant.aumnamahshivaya.ui.setup.counts.ValueWheel
import app.chant.aumnamahshivaya.ui.setup.counts.estimate
import kotlin.math.roundToInt
import app.chant.aumnamahshivaya.ui.opening.introLine

/**
 * The title and the plan (iOS: SetupView's `titleAndPlan(in:at:wave:)`): the chant's name, the count's controls crossing
 * over in the wave's light as it reaches them, why the last session stopped if it failed, Begin, and the thread of light
 * the drops are drawn down. They are drawn while light passes or the chant changes (each frame while it changes, 30 a
 * second otherwise), and stand between. `titleBottom` is the Devanagari's foot on screen (px; `onTitleBottom` reports
 * it), `originY` the screen's top in the root (px).
 */
@Composable
internal fun TitleAndPlan(
    setup: ChantSession.Phase.Setup,
    controls: ChantControls,
    change: ChantSwitch,
    light: StartScreenLight,
    wave: ChantChange,
    countPanel: CountPanel,
    ink: State<InkPalette>,
    intro: Intro?,
    titleTop: Dp,
    footer: Dp,
    away: SettingsMotion.Way,
    countAway: SettingsMotion.Way,
    panelMounted: Boolean,
    titleBottom: Float?,
    originY: () -> Float,
    changeChant: () -> Unit,
    openCountPanel: () -> Unit,
    onTitleBottom: (Float) -> Unit,
    onChosenBounds: (Rect) -> Unit,
    modifier: Modifier,
) {
    val titleReach = with(LocalDensity.current) { TITLE_REACH.toPx() }
    val frame = frameTime(
        paused = panelMounted || (change.handoff == null && light.state == StartScreenLight.State.IDLE),
        minimumInterval = 1.0 / 30,
    )
    val currentWave = rememberUpdatedState(wave)
    val lights = remember(change, light) { FrameLight(change, light, frame, currentWave) }
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = footer),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Title(
                setup.plan.chant, change,
                crossing = { lights.crossing.value }, gather = { lights.gather.value }, pour = { lights.pour.value },
                Modifier
                    .onGloballyPositioned { onTitleBottom(it.boundsInRoot().bottom - titleReach) }
                    // the name's tap reaches 12 dp beyond it, as on iOS
                    .padding(top = (titleTop - TITLE_REACH).coerceAtLeast(0.dp))
                    .settingsAway(away, fromButton = 2)
                    .introLine(intro, IntroLine.TITLE),
                changeChant = changeChant,
            )
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.settingsAway(countAway, fromButton = 1).introLine(intro, IntroLine.COUNT),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ChantCountChoices(
                        setup.plan, setup.readiness, controls, lights, wave, countPanel, openCountPanel, onChosenBounds,
                    )
                    Failure(setup.readiness)
                }
                Spacer(Modifier.height(Metrics.controlsGap.dp))
                WithAnimatedInk(ink) {
                    BeginButton(
                        lit = { lights.begin.value },
                        enabled = setup.readiness is Readiness.Ready && !change.beginBlocked,
                        onClick = { if (!change.beginBlocked) controls.begin() },
                        Modifier.settingsAway(away, fromButton = 0).introLine(intro, IntroLine.BEGIN),
                    )
                }
            }
        }
        // the thread of light the drops are drawn down, from the title's letters to where they gather
        titleBottom?.let { bottom ->
            Thread(
                phase = { lights.thread.value },
                Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (bottom - THREAD_RISE.toPx() - originY()).roundToInt()) }
                    .settingsAway(away, fromButton = 2)
                    .introLine(intro, IntroLine.TITLE),
            )
        }
    }
}

/**
 * Keep both chant layouts ready so revealing a chant only fades its controls in. Only the current chant can edit
 * the plan or position the count panel. Each one's estimate is worked out as `readiness` changes, so it shows once the
 * timings have loaded.
 */
@Composable
private fun ChantCountChoices(
    plan: SessionPlan,
    readiness: Readiness,
    controls: ChantControls,
    lights: FrameLight,
    wave: ChantChange,
    countPanel: CountPanel,
    openCountPanel: () -> Unit,
    onChosenBounds: (Rect) -> Unit,
) {
    val shivaOpacity = animateFloatAsState(
        if (plan.chant == Chant.SHIVA_SHIVA) 1f else 0f,
        changing(Stage.Setup.numberY, wave), label = "chantControls",
    )
    val unlit = remember { Lit() }
    Box(contentAlignment = Alignment.Center) {
        for (chant in Chant.entries) key(chant) {
            val selected = chant == plan.chant
            val shown = remember(plan, chant) { plan.copy(chant = chant) }
            // what it comes to, from its chant's timings once they have loaded
            val estimate = remember(shown, readiness) { estimate(shown, controls) }
            fun opacity() = if (chant == Chant.SHIVA_SHIVA) shivaOpacity.value else 1f - shivaOpacity.value
            var bounds by remember { mutableStateOf(Rect.Zero) }
            LaunchedEffect(selected, bounds) {
                if (selected && bounds != Rect.Zero) onChosenBounds(bounds)
            }
            Box(
                Modifier
                    .zIndex(if (selected) 1f else 0f)
                    .graphicsLayer { alpha = opacity() }
                    .then(if (selected) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                CompositionLocalProvider(LocalInk provides InkPalette.of(chant)) {
                    CountChoice(
                        shown, controls, estimate,
                        number = { if (opacity() > 0f) lights.number.value else unlit },
                        words = { if (opacity() > 0f) lights.words.value else unlit },
                        focus = if (countPanel == CountPanel.Closed) ValueWheel.Focus.WHEEL else ValueWheel.Focus.PANEL,
                        enabled = selected,
                        openCounts = openCountPanel,
                        onChosenBounds = { bounds = it },
                    )
                }
            }
        }
    }
}

/** How far the name's tap reaches beyond its letters (iOS: its content shape, inset by -12 pt). */
private val TITLE_REACH = 12.dp

/** How far up into the Devanagari the drops' thread starts (iOS: 6 pt above its foot). */
private val THREAD_RISE = 6.dp

/**
 * The light over the title and the plan at each renewed frame (`frame`): StartScreenLight's moment worked out once, and
 * each part read from it (the title's, the thread's, the light at each control's height, the title's crossing) its own
 * derived state, so what reads one is drawn or composed again only as that part changes. The title's glints and the
 * thread read theirs as they are drawn, and so do the controls (CountChoice, BeginButton), so passing light composes
 * nothing but its coming and going; each control's light is the one it shows (`Lit.onLettering`, `Lit.onBegin`), so
 * light that has gone by compares equal to none and draws nothing again.
 */
private class FrameLight(change: ChantSwitch, light: StartScreenLight, frame: State<Long>, wave: State<ChantChange>) {
    private val moment = derivedStateOf { light.moment(at = frame.value / 1e9, wave.value) }
    val gather = derivedStateOf { moment.value.gather }
    val pour = derivedStateOf { moment.value.pour }
    val thread = derivedStateOf { moment.value.thread }
    val number = derivedStateOf { moment.value.light(Stage.Setup.numberY).onLettering }
    val words = derivedStateOf { moment.value.light(Stage.Setup.wordsY).onLettering }
    val begin = derivedStateOf { moment.value.light(Stage.Setup.beginY).onBegin }
    val crossing = derivedStateOf { TitleCrossing.at(change.titleTime(frame.value / 1e9)) }
}

/** How far the old name has dissolved (`out`) and the new one gathered (`into`), 0 … 1: both 1 between changes. */
private data class TitleCrossing(val out: Double, val into: Double) {
    companion object {
        /** At `time` seconds into the title's change, at its pace (ChantSwitch.titleTime). */
        fun at(time: Double) = TitleCrossing(
            out = smoothstep(0.0, 1.65, time),
            into = smoothstep(0.65, ChantSwitch.titleGatheredAt, time),
        )
    }
}

/**
 * The drops' thread of light (DripThread), from just inside the title's foot down to where the drops gather, its phase
 * read as it is drawn.
 */
@Composable
private fun Thread(phase: () -> Double?, modifier: Modifier) {
    DripThread(length = THREAD_RISE + Metrics.dripGap.dp, phase, modifier)
}

/**
 * The chant's name and its Devanagari (iOS: `title(change:gather:pour:)`): a tap changes chant. While it changes, the
 * old one spreads and fades as the new one gathers in its place (`crossing`). Before each drop, light gathers in it
 * (`gather`, `pour`), read as the title is drawn.
 */
@Composable
private fun Title(
    chant: Chant,
    change: ChantSwitch,
    crossing: () -> TitleCrossing,
    gather: () -> Double,
    pour: () -> Double,
    modifier: Modifier,
    changeChant: () -> Unit,
) {
    Box(
        modifier
            .clickable(onClick = changeChant)
            .clearAndSetSemantics {
                contentDescription = chant.title
                role = Role.Button
                onClick("Switch to ${chant.other.title}") { changeChant(); true }
            }
            .padding(TITLE_REACH),
        contentAlignment = Alignment.Center,
    ) {
        // Both names are ready before the tap, with only the current name drawn between switches.
        for (name in Chant.entries) key(name) {
            MantraTitle(
                name,
                Modifier.zIndex(if (name == chant) 1f else 0f).dissolve(
                    amount = {
                        when (name) {
                            change.leaving -> crossing().out.toFloat()
                            chant -> (1 - crossing().into).toFloat()
                            else -> 1f
                        }
                    },
                    rise = 0f, spread = 0.12f, blur = 0f,
                ),
                gather = { if (name == chant) gather() else 0.0 },
                pour = { if (name == chant) pour() else 0.0 },
            )
        }
    }
}

/** Why the last session stopped, if it failed. */
@Composable
private fun Failure(readiness: Readiness) {
    val failure = when (readiness) {
        Readiness.Loading -> null
        is Readiness.Ready -> readiness.failure
        is Readiness.Unavailable -> readiness.failure
    } ?: return
    InkText(
        failure.message, Tokens.Typography.caption,
        LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()), Modifier.padding(top = 4.dp),
    )
}
