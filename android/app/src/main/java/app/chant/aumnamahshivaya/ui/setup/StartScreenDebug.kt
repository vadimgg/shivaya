package app.chant.aumnamahshivaya.ui.setup

import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.ui.setup.counts.CountDraft
import app.chant.aumnamahshivaya.ui.setup.counts.CountPanel
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * The start screen driven by debug launch extras (DebugLaunch), as taps would, so a state can be reached and
 * screenshotted on the emulator (iOS: StartScreenDebug.swift, an extension of SetupView). Debuggable builds only (the
 * launch is read only there); SetupScreen calls in from one effect, handing over what the taps would reach.
 */
internal class StartScreenDebug(
    private val setSettingsVisible: (Boolean) -> Unit,
    private val showsSettings: () -> Boolean,
    private val openCountPanel: () -> Unit,
    private val setCountPanel: (CountPanel) -> Unit,
    /** The count panel's reel held that far (dp) into a swipe, a beat after it opens (iOS: CountPanelView's own). */
    private val holdCountsSwipe: (Double) -> Unit,
    private val controls: ChantControls,
    private val plan: () -> SessionPlan,
    private val changeChant: () -> Unit,
) {
    /**
     * `settings` opens Settings; `counts` (and its extras) drives the count panel; then `shown` hands the launch back
     * without them. `settingsEvery` opens and closes Settings again and again; `switchEvery` changes chant again and
     * again, for as long as the start screen shows.
     */
    suspend fun followDebugLaunch(launch: DebugLaunch, shown: () -> Unit) {
        if (launch.has(DebugLaunch.Flag.SETTINGS) || launch.has(DebugLaunch.Flag.COUNTS)) {
            if (launch.has(DebugLaunch.Flag.SETTINGS)) setSettingsVisible(true)
            if (launch.has(DebugLaunch.Flag.COUNTS)) debugCountPanel(launch)
            shown()                                  // the launch comes back without them, and its repeats follow
            return
        }
        launch.settingsEvery?.let { s ->
            while (true) {
                delay(s.seconds)
                setSettingsVisible(!showsSettings())
            }
        }
        val s = launch.switchEvery ?: return
        while (true) {
            delay(s.seconds)
            changeChant()
        }
    }

    /**
     * Debug: opens the count panel, then (a beat apart, as taps would) chooses `countsSelect`, adds `countsAdd` on
     * dials, changes the chosen count to `countsChangeTo` on dials, sets dials for a new count (`countsAdding`) or for
     * changing the chosen one (`countsChange`), takes the chosen count off (`countsRemove`), and closes it
     * (`countsClose`); `countsSwipe` holds the reel mid-swipe.
     */
    private suspend fun debugCountPanel(launch: DebugLaunch) {
        delay(beat)
        openCountPanel()
        launch.countsSwipe?.let(holdCountsSwipe)
        launch.countsSelect?.let { n ->
            delay(beat)
            controls.selectTarget(SessionPlan.Target.Finite(n))
        }
        launch.countsAdd?.let { n ->
            delay(beat)
            setCountPanel(CountPanel.Setting(CountDraft(n, plan().measure.places, CountDraft.Purpose.Adding)))
            delay(beat)
            controls.addChoice(n)
            setCountPanel(CountPanel.Open)
        }
        launch.countsChangeTo?.let { n ->
            val old = plan().target.count ?: return@let
            delay(beat)
            setCountPanel(CountPanel.Setting(CountDraft(n, plan().measure.places, CountDraft.Purpose.Changing(old))))
            delay(beat)
            controls.changeChoice(old, n)
            setCountPanel(CountPanel.Open)
        }
        if (launch.has(DebugLaunch.Flag.COUNTS_ADDING) || launch.has(DebugLaunch.Flag.COUNTS_CHANGE)) {
            delay(beat)
            val plan = plan()
            val count = plan.target.count ?: 108
            val purpose = if (launch.has(DebugLaunch.Flag.COUNTS_CHANGE)) CountDraft.Purpose.Changing(count)
            else CountDraft.Purpose.Adding
            setCountPanel(CountPanel.Setting(CountDraft(count, plan.measure.places, purpose)))
        }
        if (launch.has(DebugLaunch.Flag.COUNTS_REMOVE)) {
            delay(beat)
            controls.removeChoice()
        }
        if (launch.has(DebugLaunch.Flag.COUNTS_CLOSE)) {
            delay(beat)
            setCountPanel(CountPanel.Closing)
        }
    }

    private companion object {
        /** A beat between the steps a launch takes, as taps would (iOS: 1.5 s). */
        val beat = 1.5.seconds
    }
}
