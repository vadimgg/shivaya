package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.chant.aumnamahshivaya.ui.components.LightBand
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.fadingMask
import app.chant.aumnamahshivaya.ui.components.reelDrag
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.linear
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.NumericText
import app.chant.aumnamahshivaya.ui.components.ScreenTitle
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import app.chant.aumnamahshivaya.ui.components.position
import app.chant.aumnamahshivaya.ui.components.rememberFocusAfter
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.settingsLine

/**
 * The count panel (iOS: CountPanelView), drawn over the start screen with the chosen count at `center` (in its
 * coordinates), where the wheel showed it, its name at `titleTop`, where the chant's name stood, and its actions above
 * the footer (`footerTop`). SetupScreen owns where it stands (`panel`, changed through `setPanel`); the panel's own
 * state, and what its gestures and actions do, are its CountPanelState's; its choices go to the session (`controls`),
 * which saves them.
 */
@Composable
internal fun CountPanelScreen(
    plan: SessionPlan,
    controls: ChantControls,
    panel: CountPanel,
    setPanel: (CountPanel) -> Unit,
    center: () -> Offset,
    titleTop: Dp,
    footerTop: Dp,
    /** Debug: holds the reel this far (dp) into a swipe, 1.5 s after it opens (StartScreenDebug; iOS: holdDebugSwipe). */
    debugSwipe: Double? = null,
) {
    val state = rememberCountPanelState(controls, plan, panel, setPanel)
    val fold = state.fold
    LaunchedEffect(Unit) { state.unfold() }
    LaunchedEffect(panel) { if (panel == CountPanel.Closing) state.foldAway() }
    /** The new count on the dials, while one is being set. */
    val draft = (panel as? CountPanel.Setting)?.draft
    val choices = plan.choices
    val chosen = choices.indexOf(plan.target).coerceAtLeast(0)
    val unit = plan.measure.word

    // The counts taken off the list stay a moment, dissolving where they stood.
    val leaving = remember { mutableStateListOf<Target>() }
    var offered by remember { mutableStateOf(choices) }
    val removed = offered.filter { it !in choices }
    LaunchedEffect(choices) {
        leaving.addAll(offered.filter { it !in choices && it !in leaving })
        leaving.removeAll(choices)
        offered = choices
    }
    // Debug: the reel held mid-swipe, as a finger would hold it (iOS: turn(by:))
    LaunchedEffect(debugSwipe) {
        val distance = debugSwipe ?: return@LaunchedEffect
        delay(1_500)
        state.holdSwipe(distance, from = chosen)
    }
    // the reel's place under the finger is read as the rows are drawn, so a turn composes nothing but its start and end
    val swiping by remember { derivedStateOf { if (state.swipe.value != null) Swiping.TURNING else Swiping.RESTING } }
    // once it has unfolded, TalkBack's focus moves to the chosen count (iOS: its accessibility focus set on appearing);
    // asked at once, TalkBack would put it back on the window's first line as the panel comes in
    val chosenFocus = rememberFocusAfter(Tokens.Motion.CountPanel.unfold, key = Unit)

    Box(
        Modifier
            .fillMaxSize()
            // the reel turns under the finger, anywhere on the panel; the count passing the middle is chosen as it does
            // (a tick each), and on letting go it settles on the nearest, carried a little by the swipe's speed
            .reelDrag(
                Reel.panel, state.swipe, minimumDistance = 8.dp,
                start = { state.startTurning() }, moved = { state.choosePassing() }, ended = { state.endTurning(it) },
            ),
    ) {
        // a tap beside the counts steps back: from the dials to the list, from the list away
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}.onTapGesture { state.back() })
        Heading(plan, controls, draft, fold, unit, titleTop)
        Box(Modifier.fillMaxSize().fadingEdges(footerTop)) {
            for (choice in (choices + removed + leaving).distinct()) {
                val i = choices.indexOf(choice)
                key(choice) {
                    PanelRow(
                        choice,
                        offset = { if (i >= 0) i - state.reelPosition() else null },
                        rest = if (i >= 0) i - chosen else null,
                        chosen = i == chosen,
                        draft = draft,
                        fold = fold,
                        swiping = swiping,
                        entering = choice !in offered,
                        unit = unit,
                        center = center,
                        focus = if (i == chosen) chosenFocus else null,
                        onTap = { if (i != chosen) state.choose(choice) else if (draft == null) state.startChanging(choice) },
                        setDial = { dial, digit -> state.setDial(dial, digit) },
                        onGone = { leaving.remove(choice) },
                    )
                }
            }
        }
        Shine(plan.target.text, state.added, center)
        Actions(plan, draft, state, center, footerTop)
    }
}

/** Whether the panel's lines have come out from the chosen count, or are folded into it (as it opens, and as it closes). */
internal enum class Fold { FOLDED, UNFOLDED }

/** Whether the reel is turning under the finger, or at rest. */
internal enum class Swiping { TURNING, RESTING }

private val Fold.way: SettingsMotion.Way
    get() = if (this == Fold.UNFOLDED) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING

/**
 * In the title's place: the measure, and beneath it what the chosen count comes to, as the reel turns and as a new count
 * is set on the dials.
 */
@Composable
private fun Heading(plan: SessionPlan, controls: ChantControls, draft: CountDraft?, fold: Fold, unit: String, titleTop: Dp) {
    val estimate = estimate(plan, controls, draft?.let { Target.Finite(it.value) } ?: plan.target)
    Column(
        Modifier.fillMaxSize().padding(top = titleTop),
        verticalArrangement = Arrangement.spacedBy(Tokens.Layout.CountPanel.headingSpacing.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScreenTitle(unit.uppercase(), Modifier.settingsLine(fold.way, order = 0, spread = 0.08f))
        NumericText(
            estimate, Tokens.Typography.soft, LocalInk.current.light(Tokens.Emphasis.Text.quiet),
            NumericText.Pace.EaseInOut(Tokens.Motion.CountPanel.estimate), Modifier.settingsLine(fold.way, order = 1),
            description = estimate.replace("≈", "about"),
        )
    }
}

/** A band of light passing down through a count as it is added and takes its place. */
@Composable
private fun Shine(text: String, added: Int, center: () -> Offset) {
    val at = remember { Animatable(1f) }
    LaunchedEffect(added) {
        if (added == 0) return@LaunchedEffect
        at.snapTo(1f)
        at.animateTo(0f, linear(Tokens.Motion.CountPanel.shineGathers))
        at.animateTo(1f, easeInOut(Tokens.Motion.CountPanel.shinePasses))
    }
    LightBand(text, Tokens.Typography.countNumeral, { at.value.toDouble() }, Modifier.position(center))
}

/** The counts fade out toward the panel's name, and just above its actions. */
private fun Modifier.fadingEdges(footerTop: Dp): Modifier = fadingMask {
    val foot = (footerTop.toPx() - 2 * Tokens.Layout.CountPanel.actionsAbove.dp.toPx()) / size.height.coerceAtLeast(1f)
    Brush.verticalGradient(
        0.12f to Color.Transparent, 0.26f to Color.Black, foot - 0.1f to Color.Black, foot to Color.Transparent,
    )
}
