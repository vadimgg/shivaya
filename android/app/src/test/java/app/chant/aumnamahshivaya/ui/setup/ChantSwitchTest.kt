package app.chant.aumnamahshivaya.ui.setup

import app.chant.aumnamahshivaya.Shared
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.ShivaGusts
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.playback.PlaybackClock
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.ui.setup.ChantSwitch.Handoff
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.PriorityQueue
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/** The change of chant's phases (ChantSwitch), on a clock of the test's own, without the snow's movie. */
class ChantSwitchTest {
    private val timings = Shared.aum.timings
    private val time = VirtualTime(now = 100.0)
    private val scope = CoroutineScope(time + Job())

    @After
    fun tearDown() = scope.cancel()

    private fun change(controls: FakeControls) =
        ChantSwitch(controls, timings, scope, snow = { null }, clock = { time.now }).apply { appeared() }

    @Test
    fun fromAumTheDropFallsThenShivaIsRevealedAndSettles() {
        val controls = FakeControls(Chant.AUM_NAMAH_SHIVAYA)
        val change = change(controls)
        assertNull(change.handoff)
        assertFalse(change.beginBlocked)
        assertEquals("no change under way: long past", 60.0, change.time(time.now), 0.0)
        assertEquals(-1.0, change.gustAge(time.now), 0.0)

        time.advanceBy(1.0)
        change.tap()
        val cue = change.handoff!!
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, cue.from)
        assertEquals(Handoff.Phase.Dropping, cue.phase)
        assertEquals("the tap releases a drop after the thread's lead-in", 101.13, cue.dropAt!!, 1e-9)
        assertEquals(ChantChange.Effect.CROWN, change.effect)
        assertEquals(cue.dropAt!! + timings.restingDropTime, change.crownRevealAt!!, 1e-9)
        assertTrue(change.isActive)
        assertEquals(Playback.PLAYING, change.picturePlayback(Chant.AUM_NAMAH_SHIVAYA))
        assertEquals(Playback.PAUSED, change.picturePlayback(Chant.SHIVA_SHIVA))
        assertTrue("Begin waits for the drop", change.beginBlocked)
        assertEquals("the drop is falling: the controls' light hasn't begun", 60.0, change.time(time.now), 0.0)

        time.advanceBy(0.2)
        change.tap()
        assertEquals("a tap mid-change is ignored", cue, change.handoff)

        time.advanceBy(cue.titleAt - time.now - 0.01)
        assertEquals(Handoff.Phase.Dropping, change.handoff!!.phase)
        assertEquals(emptyList<Chant>(), controls.selected)

        time.advanceBy(0.02)
        assertEquals(Handoff.Phase.Revealing, change.handoff!!.phase)
        assertEquals("the reveal selects the other chant", listOf(Chant.SHIVA_SHIVA), controls.selected)
        assertEquals(Chant.SHIVA_SHIVA, change.chant)
        assertEquals("and takes its tone", Chant.SHIVA_SHIVA, change.tone)
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, change.leaving)
        assertTrue("Begin waits until the picture has opened", change.beginBlocked)
        assertEquals(time.now - cue.revealAt, change.time(time.now), 1e-9)
        assertEquals(time.now - cue.revealAt, change.titleTime(time.now), 1e-9)
        assertEquals("no gusts while the chant changes", -1.0, change.gustAge(time.now), 0.0)
        assertEquals(Playback.PLAYING, change.picturePlayback(Chant.SHIVA_SHIVA))
        assertEquals(Playback.PLAYING, change.picturePlayback(Chant.AUM_NAMAH_SHIVAYA))

        time.advanceBy(0.9)
        assertEquals(Playback.PAUSED, change.picturePlayback(Chant.AUM_NAMAH_SHIVAYA))
        assertEquals(Playback.PLAYING, change.picturePlayback(Chant.SHIVA_SHIVA))

        time.advanceBy(cue.revealAt + ChantChange.Effect.CROWN.duration + 0.06 - time.now)
        assertTrue(change.handoff!!.phase is Handoff.Phase.Settled)
        assertFalse(change.isActive)
        assertFalse(change.beginBlocked)
        assertNull(change.leaving)

        time.advanceBy(cue.revealAt + ChantSwitch.glowDuration + 0.01 - time.now)
        assertNull("the glow has left the controls", change.handoff)
        assertEquals("Kailash's gusts begin as it settles", cue.revealAt + ChantSwitch.glowDuration, change.gustsFrom, 0.002)
        time.advanceBy(5.0)
        assertEquals(ShivaGusts.age(time.now - change.gustsFrom), change.gustAge(time.now), 1e-9)
    }

    @Test
    fun aTapWhileAumsDropPlaysOutLetsItFinishFirst() {
        val controls = FakeControls(Chant.AUM_NAMAH_SHIVAYA)
        val change = change(controls)
        // the screen's first drop sets off 3.5 s in and lands 0.34 s later; its light folds back to the rim 4.6 s after
        val landed = change.restingSince + KindleLight.RESTING_RISE + timings.restingDropTime
        val playedOut = landed + KindleLight.RESTING_FOLDED

        time.advanceBy(landed + 1.0 - time.now)
        change.tap()
        assertEquals("the tap waits", time.now, change.queuedAt!!, 0.0)
        assertNull("nothing is cut off: no change has begun", change.handoff)
        assertNull("so the drop playing out is still the screen's own", change.tappedDrop)
        assertFalse(change.isActive)
        assertTrue(change.isBusy)
        assertTrue("Begin waits with it", change.beginBlocked)

        time.advanceBy(1.0)
        change.tap()
        assertEquals("another tap while it waits does nothing", landed + 1.0, change.queuedAt!!, 0.0)

        time.advanceBy(playedOut - 0.01 - time.now)
        assertNull("still playing out", change.handoff)
        assertEquals(emptyList<Chant>(), controls.selected)

        time.advanceBy(0.02)
        assertNull(change.queuedAt)
        val cue = change.handoff!!
        assertEquals("then the change begins, as from a tap on the rim", Handoff.Phase.Dropping, cue.phase)
        assertEquals("its drop released after the thread's lead-in", playedOut + 0.13, cue.dropAt!!, 0.002)
        assertTrue(change.isActive)

        time.advanceBy(cue.titleAt + 0.01 - time.now)
        assertEquals(Handoff.Phase.Revealing, change.handoff!!.phase)
        assertEquals(listOf(Chant.SHIVA_SHIVA), controls.selected)
        time.advanceBy(cue.revealAt + ChantSwitch.glowDuration + 0.01 - time.now)
        assertNull(change.handoff)
        assertFalse(change.isBusy)
    }

    @Test
    fun aTapWhileAumsDropFallsStillRidesIt() {
        val change = change(FakeControls(Chant.AUM_NAMAH_SHIVAYA))
        val setOff = change.restingSince + KindleLight.RESTING_RISE
        time.advanceBy(setOff + 0.1 - time.now)
        change.tap()
        assertNull(change.queuedAt)
        assertEquals("the falling drop carries the change", setOff, change.handoff!!.dropAt!!, 1e-9)
    }

    @Test
    fun aTapOnceAumsDropHasPlayedOutBeginsAtOnce() {
        val change = change(FakeControls(Chant.AUM_NAMAH_SHIVAYA))
        val playedOut =
            change.restingSince + KindleLight.RESTING_RISE + timings.restingDropTime + KindleLight.RESTING_FOLDED
        time.advanceBy(playedOut + 0.05 - time.now)
        change.tap()
        assertNull(change.queuedAt)
        assertEquals(time.now + 0.13, change.handoff!!.dropAt!!, 1e-9)
    }

    @Test
    fun aWaitingTapLapsesWhenTheSessionLeavesTheStartScreen() {
        val controls = FakeControls(Chant.AUM_NAMAH_SHIVAYA)
        val change = change(controls)
        time.advanceBy(change.restingSince + KindleLight.RESTING_RISE + 1.0 - time.now)
        change.tap()
        assertTrue(change.queuedAt != null)
        controls.phase.value = ChantSession.Phase.Closing(ChantSession.Result(Chant.AUM_NAMAH_SHIVAYA, 108, 600.0, 0L))
        time.advanceBy(10.0)
        assertNull(change.queuedAt)
        assertNull(change.handoff)
        assertEquals(emptyList<Chant>(), controls.selected)
    }

    @Test
    fun fromShivaWithoutTheSnowTheRimIsRevealedAtOnce() {
        val controls = FakeControls(Chant.SHIVA_SHIVA)
        val change = change(controls)
        time.advanceBy(2.0)
        change.tap()
        val tappedAt = time.now
        assertEquals(Handoff.Phase.Gathering, change.handoff!!.phase)
        assertEquals(ChantChange.Effect.SNOW, change.effect)
        assertEquals(Playback.PAUSED, change.picturePlayback(Chant.SHIVA_SHIVA))
        assertEquals(Playback.PLAYING, change.picturePlayback(Chant.AUM_NAMAH_SHIVAYA))
        assertTrue("Begin waits while the snow gathers", change.beginBlocked)
        assertEquals("the title waits for the snow", 60.0, change.titleTime(time.now), 0.0)
        assertEquals("the rim comes up under the gust", tappedAt - 0.12, change.restingSince, 1e-9)

        time.advanceBy(0.0)
        val settled = change.handoff!!.phase as Handoff.Phase.Settled
        assertEquals(tappedAt, settled.at, 1e-9)
        assertEquals(listOf(Chant.AUM_NAMAH_SHIVAYA), controls.selected)
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, change.tone)
        assertFalse(change.beginBlocked)
        time.advanceBy(1.0)
        assertEquals(ChantChange.Effect.SNOW.duration + 1.0, change.time(time.now), 1e-9)

        time.advanceBy(ChantSwitch.glowDuration - ChantChange.Effect.SNOW.duration - 1.0 + 0.01)
        assertNull(change.handoff)
    }

    @Test
    fun aChangeEndsWhenTheSessionLeavesTheStartScreen() {
        val controls = FakeControls(Chant.AUM_NAMAH_SHIVAYA)
        val change = change(controls)
        change.tap()
        val cue = change.handoff!!
        controls.phase.value = ChantSession.Phase.Closing(ChantSession.Result(Chant.AUM_NAMAH_SHIVAYA, 108, 600.0, 0L))
        time.advanceBy(cue.titleAt + ChantSwitch.glowDuration - time.now)
        assertEquals("no reveal", emptyList<Chant>(), controls.selected)
        assertEquals(Chant.AUM_NAMAH_SHIVAYA, change.tone)
        assertEquals(Handoff.Phase.Dropping, change.handoff!!.phase)

        val other = change(controls)
        other.tap()
        assertNull("away from the start screen a tap does nothing", other.handoff)
    }

    @Test
    fun theSplashHandsOverAFullyRisenRim() {
        val change = change(FakeControls(Chant.AUM_NAMAH_SHIVAYA))
        change.openedAt(50.0)
        assertEquals(50.0 - KindleLight.RESTING_RISE, change.restingSince, 1e-9)
        assertEquals(change.restingSince, change.gustsFrom, 0.0)
    }
}

/** The session's start screen, as far as the change reads it and asks of it: its chant, selected as the change asks. */
private class FakeControls(chant: Chant) : ChantControls {
    val selected = mutableListOf<Chant>()

    override val phase = MutableStateFlow<ChantSession.Phase>(setup(chant))
    override val clock: StateFlow<PlaybackClock?> = MutableStateFlow(null)
    override val elapsed = 0.0
    override val kailash: StateFlow<KailashChoreography?> = MutableStateFlow(null)
    override val afterChant = ChantPreferences.AfterChant.SHANTI

    override fun selectChant(chant: Chant) {
        selected += chant
        phase.value = setup(chant)
    }

    private fun setup(chant: Chant) = ChantSession.Phase.Setup(
        SessionPlan(
            chant, SessionPlan.Measure.ROUNDS, ChantPreferences.LengthOptions.ROUNDS_OR_MINUTES, emptyMap(),
            mapOf(SessionPlan.Measure.ROUNDS to listOf(108), SessionPlan.Measure.MINUTES to listOf(15)),
        ),
        ChantSession.Readiness.Loading, ChantPreferences.Visuals.Throughout, ChantPreferences.AfterChant.SHANTI,
    )

    override fun display(at: Double): SessionDisplay.Sample = unused()
    override fun sampleLevel(): Double = unused()
    override fun limit(plan: SessionPlan, target: SessionPlan.Target): SessionPlan.Limit? = unused()
    override fun selectMeasure(measure: SessionPlan.Measure) = unused()
    override fun selectTarget(target: SessionPlan.Target) = unused()
    override fun addChoice(count: Int) = unused()
    override fun changeChoice(old: Int, to: Int) = unused()
    override fun removeChoice() = unused()
    override fun selectVisuals(visuals: ChantPreferences.Visuals) = unused()
    override fun selectLengthOptions(options: ChantPreferences.LengthOptions) = unused()
    override fun selectAfterChant(afterChant: ChantPreferences.AfterChant) = unused()
    override fun begin() = unused()
    override fun pause(runId: Long) = unused()
    override fun resume(runId: Long) = unused()
    override fun stop(runId: Long) = unused()
    override fun returnHome() = unused()
    override fun choose(mode: SessionDisplay.Mode) = unused()

    private fun unused(): Nothing = error("not asked of the start screen's change")
}

/**
 * Virtual time for the change's coroutines: what they dispatch runs, and their delays end, only as the test advances
 * the clock (`now`, seconds), in order.
 */
@OptIn(InternalCoroutinesApi::class)
private class VirtualTime(var now: Double) : CoroutineDispatcher(), Delay {
    private class Task(val at: Double, val order: Long, val block: Runnable)

    private val tasks = PriorityQueue(compareBy<Task>({ it.at }, { it.order }))
    private var order = 0L

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tasks += Task(now, order++, block)
    }

    override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
        val task = Task(now + timeMillis / 1000.0, order++) { continuation.resume(Unit) }
        tasks += task
        continuation.invokeOnCancellation { tasks.remove(task) }
    }

    /** Runs what falls due over the next `seconds`, the clock standing at each task's time as it runs. */
    fun advanceBy(seconds: Double) {
        val until = now + seconds
        while (true) {
            val next = tasks.peek()?.takeIf { it.at <= until } ?: break
            tasks.poll()
            now = maxOf(now, next.at)
            next.block.run()
        }
        now = until
    }
}
