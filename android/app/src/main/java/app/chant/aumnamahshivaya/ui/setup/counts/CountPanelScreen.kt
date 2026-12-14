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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import app.chant.aumnamahshivaya.ui.components.LightBand
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.ReelSwipe
import app.chant.aumnamahshivaya.ui.components.reelDrag
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.FocusRequester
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
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.settingsLine
import kotlin.math.roundToInt

/**
 * The count panel (iOS: CountPanelView), drawn over the start screen with the chosen count at `center` (in its
 * coordinates), where the wheel showed it, its name at `titleTop`, where the chant's name stood, and its actions above
 * the footer (`footerTop`). SetupScreen owns its state (`panel`, changed through `setPanel`); its choices go to the
 * session (`controls`), which saves them.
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
    var fold by remember { mutableStateOf(Fold.FOLDED) }
    LaunchedEffect(Unit) { fold = Fold.UNFOLDED }
    LaunchedEffect(panel) { if (panel == CountPanel.Closing) fold = Fold.FOLDED }
    val swipe = remember { mutableStateOf<ReelSwipe?>(null) }
    /** Counts added: each brings a pass of light through it. */
    var added by remember { mutableIntStateOf(0) }
    /** The new count on the dials, while one is being set. */
    val draft = (panel as? CountPanel.Setting)?.draft
    val choices = plan.choices
    val chosen = choices.indexOf(plan.target).coerceAtLeast(0)
    val unit = plan.measure.word

    // what the panel does reads the latest panel and plan: its gestures outlive a composition
    val currentPanel by rememberUpdatedState(panel)
    val currentPlan by rememberUpdatedState(plan)

    /**
     * Where the reel stands, in places: the chosen count, or under the finger while it turns (a little past either end,
     * as it gives).
     */
    fun reelPosition(plan: SessionPlan): Double {
        val choices = plan.choices
        val current = swipe.value ?: return choices.indexOf(plan.target).coerceAtLeast(0).toDouble()
        return current.position(Reel.panel).coerceIn(-0.35, choices.lastIndex + 0.35)
    }

    fun nearest(position: Double, plan: SessionPlan): Target =
        plan.choices.let { it[position.roundToInt().coerceIn(0, it.lastIndex)] }

    fun back() = setPanel(currentPanel.back())

    fun choose(choice: Target) = controls.selectTarget(choice)

    /** Chooses the count passing the middle as the reel turns, while the panel is open. */
    fun choosePassing() {
        if (currentPanel != CountPanel.Open) return
        val passing = nearest(reelPosition(currentPlan), currentPlan)
        if (passing != currentPlan.target) choose(passing)
    }

    /** Dials for a new count begin at the chosen one (the largest, when the loop is chosen). */
    fun startAdding() {
        val plan = currentPlan
        val from = plan.target.count ?: plan.choices.mapNotNull { it.count }.lastOrNull() ?: 1
        setPanel(CountPanel.Setting(CountDraft(from, plan.measure.places, CountDraft.Purpose.Adding)))
    }

    /** A tap on the chosen count turns its own digits into dials to change it (the loop has none: it closes). */
    fun startChanging(choice: Target) {
        val count = choice.count ?: return back()
        setPanel(CountPanel.Setting(CountDraft(count, currentPlan.measure.places, CountDraft.Purpose.Changing(count))))
    }

    fun setDial(dial: Int, digit: Int) {
        val setting = currentPanel as? CountPanel.Setting ?: return
        setPanel(CountPanel.Setting(setting.draft.set(dial, digit)))
    }

    /**
     * Adds the count set on the dials, or puts it in place of the one being changed, in its order among the others
     * (choosing it, if it is offered already), and a pass of light goes through it.
     */
    fun confirmSetting() {
        val setting = (currentPanel as? CountPanel.Setting)?.draft ?: return
        if (setting.value !in currentPlan.measure.range) return
        when (val purpose = setting.purpose) {
            CountDraft.Purpose.Adding -> controls.addChoice(setting.value)
            is CountDraft.Purpose.Changing -> controls.changeChoice(purpose.count, setting.value)
        }
        setPanel(CountPanel.Open)
        added++
    }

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
        if (currentPanel != CountPanel.Open) return@LaunchedEffect
        swipe.value = (swipe.value ?: ReelSwipe(chosen.toDouble())).copy(distance = distance)
        choosePassing()
    }
    // the reel's place under the finger is read as the rows are drawn, so a turn composes nothing but its start and end
    val swiping by remember { derivedStateOf { if (swipe.value != null) Swiping.TURNING else Swiping.RESTING } }
    // once it has unfolded, TalkBack's focus moves to the chosen count (iOS: its accessibility focus set on appearing);
    // asked at once, TalkBack would put it back on the window's first line as the panel comes in
    val chosenFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay((Tokens.Motion.CountPanel.unfold * 1_000).toLong())
        chosenFocus.requestFocus()
    }

    Box(
        Modifier
            .fillMaxSize()
            // the reel turns under the finger, anywhere on the panel; the count passing the middle is chosen as it does
            // (a tick each), and on letting go it settles on the nearest, carried a little by the swipe's speed
            .reelDrag(
                Reel.panel, swipe, minimumDistance = 8.dp,
                start = { if (currentPanel == CountPanel.Open) reelPosition(currentPlan) else null },
                moved = { choosePassing() },
                ended = { carried ->
                    if (currentPanel == CountPanel.Open) choose(nearest(carried, currentPlan))
                    swipe.value = null
                },
            ),
    ) {
        // a tap beside the counts steps back: from the dials to the list, from the list away
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}.onTapGesture { back() })
        Heading(plan, controls, draft, fold, unit, titleTop)
        Box(Modifier.fillMaxSize().fadingEdges(footerTop)) {
            for (choice in (choices + removed + leaving).distinct()) {
                val i = choices.indexOf(choice)
                key(choice) {
                    PanelRow(
                        choice,
                        offset = { if (i >= 0) i - reelPosition(currentPlan) else null },
                        rest = if (i >= 0) i - chosen else null,
                        chosen = i == chosen,
                        draft = draft,
                        fold = fold,
                        swiping = swiping,
                        entering = choice !in offered,
                        unit = unit,
                        center = center,
                        focus = if (i == chosen) chosenFocus else null,
                        onTap = { if (i != chosen) choose(choice) else if (draft == null) startChanging(choice) },
                        setDial = { dial, digit -> setDial(dial, digit) },
                        onGone = { leaving.remove(choice) },
                    )
                }
            }
        }
        Shine(plan.target.text, added, center)
        Actions(
            plan, draft, fold, center, footerTop,
            back = { back() }, startAdding = { startAdding() }, confirmSetting = { confirmSetting() },
            remove = { controls.removeChoice() },
        )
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
            estimate, Tokens.Typography.soft, LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.quiet.toFloat()),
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
private fun Modifier.fadingEdges(footerTop: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val foot = (footerTop.toPx() - 2 * Tokens.Layout.CountPanel.actionsAbove.dp.toPx()) / size.height.coerceAtLeast(1f)
            drawRect(
                Brush.verticalGradient(
                    0.12f to Color.Transparent, 0.26f to Color.Black, foot - 0.1f to Color.Black, foot to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
