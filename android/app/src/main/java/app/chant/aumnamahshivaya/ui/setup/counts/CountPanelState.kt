package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.ReelSwipe
import kotlin.math.roundToInt

/**
 * The count panel's own state (iOS: CountPanelView's `@State`s: `fold`, `swipe`, `added`), and what its gestures and
 * actions do: they read the latest panel and plan (`panel`, `plan`), as its gestures outlive a composition, change the
 * panel through `setPanel` (the start screen owns it), and send its choices to the session (`controls`), which saves
 * them. The reel's place under the finger (`swipe`) is read as the rows are drawn, so a turn composes nothing but its
 * start and end.
 */
@Stable
internal class CountPanelState(
    private val controls: ChantControls,
    private val panel: State<CountPanel>,
    private val plan: State<SessionPlan>,
    private val setPanel: State<(CountPanel) -> Unit>,
) {
    /** Whether its lines have come out from the chosen count, or are folded into it (as it opens, and as it closes). */
    var fold: Fold by mutableStateOf(Fold.FOLDED)
        private set

    /** The reel under the finger, while it turns. */
    val swipe: MutableState<ReelSwipe?> = mutableStateOf(null)

    /** Counts added: each brings a pass of light through it. */
    var added: Int by mutableIntStateOf(0)
        private set

    /** Its lines come out from the chosen count, as it opens. */
    fun unfold() {
        fold = Fold.UNFOLDED
    }

    /** Its lines fold back into the chosen count, as it closes. */
    fun foldAway() {
        fold = Fold.FOLDED
    }

    /**
     * Where the reel stands, in places: the chosen count, or under the finger while it turns (a little past either end,
     * as it gives). Read as it is drawn, and as the finger moves.
     */
    fun reelPosition(): Double {
        val choices = plan.value.choices
        val current = swipe.value ?: return choices.indexOf(plan.value.target).coerceAtLeast(0).toDouble()
        return current.position(Reel.panel).coerceIn(-0.35, choices.lastIndex + 0.35)
    }

    /** The count nearest `position` on the reel. */
    fun nearest(position: Double): Target =
        plan.value.choices.let { it[position.roundToInt().coerceIn(0, it.lastIndex)] }

    /** A step back: from the dials to the list, from the list away. */
    fun back() = setPanel.value(panel.value.back())

    fun choose(choice: Target) = controls.selectTarget(choice)

    /** Where the reel stands as the finger takes it, while the panel is open (else it doesn't turn). */
    fun startTurning(): Double? = if (panel.value == CountPanel.Open) reelPosition() else null

    /** Chooses the count passing the middle as the reel turns, while the panel is open. */
    fun choosePassing() {
        if (panel.value != CountPanel.Open) return
        val passing = nearest(reelPosition())
        if (passing != plan.value.target) choose(passing)
    }

    /**
     * Debug: the reel held `distance` (dp) into a swipe, as a finger would hold it (iOS: turn(by:)), from the count at
     * `from` if it isn't turning yet, while the panel is open.
     */
    fun holdSwipe(distance: Double, from: Int) {
        if (panel.value != CountPanel.Open) return
        swipe.value = (swipe.value ?: ReelSwipe(from.toDouble())).copy(distance = distance)
        choosePassing()
    }

    /** The finger lets go, the reel carried on to `carried`: the nearest count is chosen, while the panel is open. */
    fun endTurning(carried: Double) {
        if (panel.value == CountPanel.Open) choose(nearest(carried))
        swipe.value = null
    }

    /** Dials for a new count begin at the chosen one (the largest, when the loop is chosen). */
    fun startAdding() {
        val plan = plan.value
        val from = plan.target.count ?: plan.choices.mapNotNull { it.count }.lastOrNull() ?: 1
        setPanel.value(CountPanel.Setting(CountDraft(from, plan.measure.places, CountDraft.Purpose.Adding)))
    }

    /** A tap on the chosen count turns its own digits into dials to change it (the loop has none: it closes). */
    fun startChanging(choice: Target) {
        val count = choice.count ?: return back()
        setPanel.value(CountPanel.Setting(CountDraft(count, plan.value.measure.places, CountDraft.Purpose.Changing(count))))
    }

    fun setDial(dial: Int, digit: Int) {
        val setting = panel.value as? CountPanel.Setting ?: return
        setPanel.value(CountPanel.Setting(setting.draft.set(dial, digit)))
    }

    /**
     * Adds the count set on the dials, or puts it in place of the one being changed, in its order among the others
     * (choosing it, if it is offered already), and a pass of light goes through it.
     */
    fun confirmSetting() {
        val setting = (panel.value as? CountPanel.Setting)?.draft ?: return
        if (setting.value !in plan.value.measure.range) return
        when (val purpose = setting.purpose) {
            CountDraft.Purpose.Adding -> controls.addChoice(setting.value)
            is CountDraft.Purpose.Changing -> controls.changeChoice(purpose.count, setting.value)
        }
        setPanel.value(CountPanel.Open)
        added++
    }

    fun remove() = controls.removeChoice()
}

/** The count panel's state for `plan` and `panel` (the latest of each, and of `setPanel`, as its gestures read them). */
@Composable
internal fun rememberCountPanelState(
    controls: ChantControls,
    plan: SessionPlan,
    panel: CountPanel,
    setPanel: (CountPanel) -> Unit,
): CountPanelState {
    val currentPanel = rememberUpdatedState(panel)
    val currentPlan = rememberUpdatedState(plan)
    val currentSetPanel = rememberUpdatedState(setPanel)
    return remember(controls) { CountPanelState(controls, currentPanel, currentPlan, currentSetPanel) }
}
