package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.runtime.mutableStateOf
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.ui.components.ReelSwipe
import app.chant.aumnamahshivaya.ui.setup.counts.CountDraft.Purpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

/** What the count panel's gestures and actions do (CountPanelState), against a session that keeps the plan. */
class CountPanelStateTest {
    private val plan = mutableStateOf(
        SessionPlan(
            Chant.AUM_NAMAH_SHIVAYA, Measure.ROUNDS, ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES, emptyMap(),
            mapOf(Measure.ROUNDS to listOf(27, 108, 1008)),
        ),
    )
    private val panel = mutableStateOf<CountPanel>(CountPanel.Open)

    /** The requests made of the session, each as "name(arguments)". */
    private val requests = mutableListOf<String>()

    /** The session as the count panel reaches it: each choice changes the plan, as ChantSession's do. */
    private val controls = Proxy.newProxyInstance(
        ChantControls::class.java.classLoader, arrayOf(ChantControls::class.java),
    ) { _, method, args ->
        val given = args.orEmpty()
        requests += "${method.name}(${given.joinToString()})"
        plan.value = when (method.name) {
            "selectTarget" -> plan.value.withTarget(given[0] as Target)
            "addChoice" -> plan.value.addChoice(given[0] as Int)
            "changeChoice" -> plan.value.changeChoice(given[0] as Int, given[1] as Int)
            "removeChoice" -> plan.value.removeChoice()
            else -> error("${method.name} not asked of the count panel")
        }
        null
    } as ChantControls

    private val state = CountPanelState(controls, panel, plan, mutableStateOf({ it: CountPanel -> panel.value = it }))

    @Test
    fun addingBeginsAtTheChosenCountAndAddsWhatTheDialsSet() {
        state.startAdding()
        assertEquals(CountPanel.Setting(CountDraft(108, places = 4, Purpose.Adding)), panel.value)
        state.setDial(0, 2)
        state.confirmSetting()
        assertEquals(listOf("addChoice(2108)"), requests)
        assertEquals(Target.Finite(2108), plan.value.target)
        assertEquals(CountPanel.Open, panel.value)
        assertEquals("a pass of light through it", 1, state.added)
    }

    @Test
    fun addingWhileTheLoopIsChosenBeginsAtTheLargestCount() {
        plan.value = plan.value.withTarget(Target.Loop)
        state.startAdding()
        assertEquals(CountPanel.Setting(CountDraft(1008, places = 4, Purpose.Adding)), panel.value)
    }

    @Test
    fun aTapOnTheChosenCountChangesItAndTheLoopClosesThePanel() {
        state.startChanging(Target.Finite(108))
        state.setDial(3, 9)
        state.confirmSetting()
        assertEquals(listOf("changeChoice(108, 109)"), requests)
        assertEquals(Target.Finite(109), plan.value.target)

        state.startChanging(Target.Loop)
        assertEquals(CountPanel.Closing, panel.value)
    }

    @Test
    fun aCountOutOfRangeIsNotAdded() {
        panel.value = CountPanel.Setting(CountDraft(listOf(0, 0, 0, 0), lead = 0, Purpose.Adding))
        state.confirmSetting()
        assertEquals(emptyList<String>(), requests)
        assertEquals(0, state.added)
        assertEquals(CountPanel.Setting(CountDraft(listOf(0, 0, 0, 0), lead = 0, Purpose.Adding)), panel.value)
    }

    @Test
    fun theReelTurnsOnlyWhileTheListIsOpen() {
        assertEquals("at rest on the chosen count", 1.0, state.reelPosition(), 0.0)
        assertEquals(1.0, state.startTurning()!!, 0.0)
        state.swipe.value = ReelSwipe(from = 1.0)
        state.endTurning(carried = 0.2)
        assertEquals(listOf("selectTarget(${Target.Finite(27)})"), requests)
        assertNull(state.swipe.value)

        state.startAdding()
        assertNull("not on the dials", state.startTurning())
        state.endTurning(carried = 2.0)
        state.choosePassing()
        assertEquals(1, requests.size)
    }

    @Test
    fun backStepsFromTheDialsToTheListThenAway() {
        state.startAdding()
        state.back()
        assertEquals(CountPanel.Open, panel.value)
        state.back()
        assertEquals(CountPanel.Closing, panel.value)
    }

    @Test
    fun itsLinesUnfoldAndFold() {
        assertEquals(Fold.FOLDED, state.fold)
        state.unfold()
        assertEquals(Fold.UNFOLDED, state.fold)
        state.foldAway()
        assertEquals(Fold.FOLDED, state.fold)
    }
}
