package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.focusable
import app.chant.aumnamahshivaya.ui.components.LightBand
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.ReelSwipe
import app.chant.aumnamahshivaya.ui.components.dissolve
import app.chant.aumnamahshivaya.ui.components.reelDrag
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.linear
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.CountNumeral
import app.chant.aumnamahshivaya.ui.components.NumericText
import app.chant.aumnamahshivaya.ui.components.ScreenTitle
import app.chant.aumnamahshivaya.ui.components.WordButton
import app.chant.aumnamahshivaya.ui.components.WordDot
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import app.chant.aumnamahshivaya.ui.components.position
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.settingsLine
import kotlin.math.abs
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
private enum class Fold { FOLDED, UNFOLDED }

/** Whether the reel is turning under the finger, or at rest. */
private enum class Swiping { TURNING, RESTING }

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

/**
 * A count `offset` places from the middle of the reel (read as it is drawn; `rest` places, from the chosen count, at
 * rest): large there (on dials while setting one), smaller and fainter the farther it is, out of sight while a new count
 * is set. Taken off the list (`offset` and `rest` null), it dissolves where it stood; added, it gathers in place
 * (`entering`).
 */
@Composable
private fun PanelRow(
    choice: Target,
    offset: () -> Double?,
    rest: Int?,
    chosen: Boolean,
    draft: CountDraft?,
    fold: Fold,
    swiping: Swiping,
    entering: Boolean,
    unit: String,
    center: () -> Offset,
    /** Where TalkBack's focus is moved to it, for the chosen count. */
    focus: FocusRequester?,
    onTap: () -> Unit,
    setDial: (Int, Int) -> Unit,
    onGone: () -> Unit,
) {
    val currentTap by rememberUpdatedState(onTap)
    // where it stands: following the finger, or gliding to its place, from where the finger left it
    val glided = remember { Animatable((rest ?: 0).toFloat()) }
    val turned = remember { TurnedPlace() }
    LaunchedEffect(rest, swiping) {
        if (rest == null || swiping == Swiping.TURNING) return@LaunchedEffect
        turned.place?.let { glided.snapTo(it.toFloat()) }
        turned.place = null
        glided.animateTo(rest.toFloat(), Reel.glide())
    }
    /** Where it stands now (places from the middle), read as it is drawn. */
    fun at(): Double {
        val underFinger = if (swiping == Swiping.TURNING) offset() else null
        if (underFinger != null) turned.place = underFinger
        return underFinger ?: glided.value.toDouble()
    }
    val unfolding = fold == Fold.UNFOLDED
    // how far out it stands, for when it unfolds (composed again only as that changes)
    val currentAt by rememberUpdatedState(::at)
    val order by remember { derivedStateOf { abs(currentAt()).roundToInt() } }
    val travel by animateFloatAsState(if (unfolding) 1f else 0f, CountPanelMotion.row(order, unfolding), label = "travel")
    val setting by animateFloatAsState(if (draft != null) 1f else 0f, CountPanelMotion.dials(), label = "setting")
    val dials by animateFloatAsState(if (chosen && draft != null) 1f else 0f, CountPanelMotion.dials(), label = "dials")
    // its dials while it is being set, and those it last showed while they fade
    val setDraft = draft.takeIf { chosen }
    var lastDraft by remember { mutableStateOf<CountDraft?>(null) }
    LaunchedEffect(setDraft) { if (setDraft != null) lastDraft = setDraft }
    // taken off (1) or in place (0)
    val presence = remember { Animatable(if (entering) 1f else 0f) }
    // off the list it has no place at rest (`offset` is a function, never null itself): left in place, a count changed
    // or taken off stayed drawn over the one put in its place, "11" changed to "1" showing as "111"
    val gone = rest == null
    LaunchedEffect(gone) {
        presence.animateTo(if (gone) 1f else 0f, Reel.glide())
        if (gone) onGone()
    }

    val others = unfolding && draft == null
    val takesTaps = !gone && (chosen || others)
    // Keep both views while they cross-fade, but read intermediate opacity only in their drawing layers.
    val numberVisible by remember { derivedStateOf { dials < 1 } }
    val dialsVisible by remember { derivedStateOf { dials > 0 } }
    val shownDials = (setDraft ?: lastDraft).takeIf { dialsVisible }
    Box(
        Modifier
            .position(center)
            .graphicsLayer {
                val at = at()
                val scale = Reel.panel.scale(at).toFloat()
                scaleX = scale
                scaleY = scale
                // the others show as the reel does once unfolded, and not while a count is set on dials
                val alone = if (chosen) 1f else 0f
                val shown = travel * (1 - setting)
                alpha = (alone + (Reel.panel.opacity(at).toFloat() - alone) * shown).coerceIn(0f, 1f)
                translationY = (Reel.panel.position(at) * travel).dp.toPx()
            }
            .dissolve({ presence.value.coerceIn(0f, 1f) }, rise = 0f, spread = 0.12f, blur = 6f)
            .then(if (focus != null) Modifier.focusRequester(focus).focusable() else Modifier)
            .then(
                if (takesTaps) Modifier.onTapGesture { currentTap() } else Modifier,
            )
            // a count that can't be seen or used (the others while dials are up or folded, one dissolving) leaves TalkBack
            .then(
                if (shownDials != null && chosen) Modifier
                else if (!takesTaps && !chosen) Modifier.clearAndSetSemantics {}
                else Modifier.clearAndSetSemantics {
                    contentDescription = if (chosen) "${choice.text} $unit, chosen" else choice.text
                    role = Role.Button
                    val hint = when {
                        !chosen -> "Chooses it"
                        choice == Target.Loop -> "Closes the counts"
                        else -> "Changes it"
                    }
                    if (takesTaps) onClick(hint) { currentTap(); true }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (numberVisible) CountNumeral(choice.text, Modifier.graphicsLayer { alpha = 1 - dials })
        if (shownDials != null) DigitDials(shownDials, setDial, Modifier.graphicsLayer { alpha = dials })
    }
}

/**
 * Where a count last stood under the finger, written as it is drawn while the reel turns, for its glide to start from
 * as the finger lets go; not observed, as nothing is drawn from it.
 */
private class TurnedPlace {
    var place: Double? = null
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

/**
 * The panel's two actions, one quiet line of carved capitals above the footer: remove the chosen count and add one; on
 * the dials, cancel and add (or save a change).
 */
@Composable
private fun Actions(
    plan: SessionPlan,
    draft: CountDraft?,
    fold: Fold,
    center: () -> Offset,
    footerTop: Dp,
    back: () -> Unit,
    startAdding: () -> Unit,
    confirmSetting: () -> Unit,
    remove: () -> Unit,
) {
    val removing = draft == null
    val saving = draft != null && draft.purpose != CountDraft.Purpose.Adding
    val showing = fold == Fold.UNFOLDED
    val shown by animateFloatAsState(if (showing) 1f else 0f, CountPanelMotion.buttons(showing), label = "actions")
    val y = with(LocalDensity.current) { (footerTop - Tokens.Layout.CountPanel.actionsAbove.dp).toPx() }
    Row(
        Modifier
            .position { Offset(center().x, y) }
            .graphicsLayer { alpha = shown }
            .then(if (showing) Modifier else Modifier.clearAndSetSemantics {}.withholdingTaps()),
        horizontalArrangement = Arrangement.spacedBy(Tokens.Layout.CountPanel.actionSpacing.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordButton(
            if (removing) "REMOVE" else "CANCEL", onClick = if (removing) remove else back,
            enabled = !removing || plan.canRemoveChoice,
            description = if (removing) "Remove ${plan.target.text}" else "Cancel",
        )
        WordDot()
        WordButton(
            if (saving) "SAVE" else "ADD", onClick = if (removing) startAdding else confirmSetting,
            enabled = draft == null || draft.value in plan.measure.range,
            description = draft?.let { if (saving) "Save ${it.value}" else "Add ${it.value}" } ?: "Add a count",
        )
    }
}

/** Takes the touches before the content can (while the actions are going). */
private fun Modifier.withholdingTaps(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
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
