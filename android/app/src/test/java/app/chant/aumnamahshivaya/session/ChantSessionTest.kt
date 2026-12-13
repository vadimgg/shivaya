package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.DebugLaunch
import app.chant.aumnamahshivaya.MemoryPreferences
import app.chant.aumnamahshivaya.Shared
import app.chant.aumnamahshivaya.TestTimelines
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.playback.ChantPlaybackAction
import app.chant.aumnamahshivaya.playback.ChantPlaybackOutcome
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.playback.PlaybackClock
import app.chant.aumnamahshivaya.playback.PlaybackFailure
import app.chant.aumnamahshivaya.session.ChantPlayer.End
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

/** The session's phases and requests, with a player that only records what it is asked. */
class ChantSessionTest {
    private val aum = TestTimelines.aum
    private val shiva = TestTimelines.shiva

    @Test
    fun beginCapturesThePlanAndCompletedRunProducesAResult() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = session(player, store)
        session.selectTarget(Target.Finite(2))
        session.selectMeasure(Measure.MINUTES)
        session.selectTarget(Target.Finite(5))
        session.selectChant(Chant.AUM_NAMAH_SHIVAYA)
        session.selectTarget(Target.Loop)
        session.selectChant(Chant.SHIVA_SHIVA)
        assertEquals(Target.Finite(5), (session.phase.value as Phase.Setup).plan.target)
        session.selectMeasure(Measure.ROUNDS)
        session.begin()
        val run = requireNotNull(player.run)
        assertEquals(2, run.limit?.count)
        session.selectChant(Chant.AUM_NAMAH_SHIVAYA)
        session.onPlaybackEvent(run.id - 1, PlaybackEvent.Playing)
        assertTrue(session.phase.value is Phase.Starting)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEvent(run.id, PlaybackEvent.Paused)
        assertEquals(Phase.Paused(run), session.phase.value)
        assertEquals(Playback.PAUSED, session.phase.value.playback)
        session.onPlaybackEnded(run.id, End.Played(45.0))
        assertEquals(Phase.Closing(ChantSession.Result(Chant.SHIVA_SHIVA, 2, 45.0, NOW)), session.phase.value)

        val restored = session(PlayerSpy(), store)
        assertEquals("the result is kept until Return", session.phase.value, restored.phase.value)
        restored.returnHome()
        assertTrue(restored.phase.value is Phase.Setup)
        assertNull(ChantPreferences(store).result)
    }

    @Test
    fun theRunCapturesTheVisualsAtBegin() {
        val player = PlayerSpy()
        val session = session(player)
        session.selectVisuals(ChantPreferences.Visuals.Off)
        assertEquals(ChantPreferences.Visuals.Off, (session.phase.value as Phase.Setup).visuals)
        session.begin()
        assertEquals(ChantPreferences.Visuals.Off, player.run?.visuals)
    }

    @Test
    fun settingsLengthOptionsAreSavedAndShapeThePlanOnlyFromTheStartScreen() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = session(player, store)
        session.selectLengthOptions(ChantPreferences.LengthOptions.MINUTES)
        val plan = (session.phase.value as Phase.Setup).plan
        assertEquals(ChantPreferences.LengthOptions.MINUTES, plan.lengthOptions)
        assertEquals(Measure.MINUTES, plan.measure)
        assertEquals(ChantPreferences.LengthOptions.MINUTES, ChantPreferences(store).lengthOptions)

        session.begin()
        session.selectLengthOptions(ChantPreferences.LengthOptions.ROUNDS)
        assertEquals("not during a session", ChantPreferences.LengthOptions.MINUTES, ChantPreferences(store).lengthOptions)
    }

    @Test
    fun settingsAfterChantIsSavedAndShownOnlyFromTheStartScreen() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = session(player, store)
        assertEquals(ChantPreferences.AfterChant.SHANTI, (session.phase.value as Phase.Setup).afterChant)
        session.selectAfterChant(ChantPreferences.AfterChant.MEDITATION_TIMER)
        assertEquals(ChantPreferences.AfterChant.MEDITATION_TIMER, (session.phase.value as Phase.Setup).afterChant)
        assertEquals(ChantPreferences.AfterChant.MEDITATION_TIMER, ChantPreferences(store).afterChant)

        session.begin()
        session.selectAfterChant(ChantPreferences.AfterChant.SHANTI)
        assertEquals("not during a session", ChantPreferences.AfterChant.MEDITATION_TIMER, ChantPreferences(store).afterChant)
    }

    @Test
    fun countChoicesAreSavedOnlyFromTheStartScreen() {
        val store = MemoryPreferences()
        val session = session(PlayerSpy(), store)
        session.addChoice(500)
        val plan = (session.phase.value as Phase.Setup).plan
        assertEquals(Target.Finite(500), plan.target)
        assertTrue(Target.Finite(500) in plan.choices)
        assertTrue("500 among the rounds", 500 in ChantPreferences(store).choices.getValue(Measure.ROUNDS))
        assertTrue("only the changed list is saved", "minuteChoices" !in store.values)
        session.changeChoice(500, to = 600)
        session.removeChoice()
        assertEquals(ChantPreferences.defaultChoices[Measure.ROUNDS], ChantPreferences(store).choices[Measure.ROUNDS])
        assertEquals(Target.Finite(1008), (session.phase.value as Phase.Setup).plan.target)

        session.begin()
        session.addChoice(7)
        assertTrue("not during a session", 7 !in ChantPreferences(store).choices.getValue(Measure.ROUNDS))
    }

    @Test
    fun aStopReturnsToTheStartWithNoWordWhetherPausedOrStarting() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val paused = requireNotNull(player.run)
        session.onPlaybackEvent(paused.id, PlaybackEvent.Playing)
        session.onPlaybackEvent(paused.id, PlaybackEvent.Paused)
        session.stop(paused.id)
        assertEquals(Phase.Stopping(paused), session.phase.value)
        assertEquals(1, player.stops)
        session.onPlaybackEnded(paused.id, End.Stopped)
        assertEquals("a Stop is no failure", Readiness.Ready(requireNotNull(paused.limit), null), readiness(session))

        session.begin()
        val starting = requireNotNull(player.run)
        session.stop(starting.id)
        assertEquals(Phase.Stopping(starting), session.phase.value)
        session.onPlaybackEnded(starting.id, End.Stopped)
        assertNull("a Stop is no failure", failure(session))
    }

    @Test
    fun anInterruptionWhileStartingAsksThePlayerToPause() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Interrupted)
        assertEquals(1, player.pauses)
        assertEquals(Phase.Starting(run), session.phase.value)
    }

    @Test
    fun manualStopWinsOverNaturalEndAndOldCallbacksCannotFinishANewRun() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val oldRun = requireNotNull(player.run)
        session.stop(oldRun.id)
        assertEquals(Phase.Stopping(oldRun), session.phase.value)
        session.onPlaybackEnded(oldRun.id, End.Played(100_000.0))
        assertTrue(session.phase.value is Phase.Setup)

        session.selectTarget(Target.Loop)
        session.begin()
        assertNull(player.run?.limit)
        session.onPlaybackEnded(oldRun.id, End.Stopped)
        assertTrue(session.phase.value is Phase.Starting)
    }

    @Test
    fun failuresReturnToSetupWithTheirReason() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        session.onPlaybackEnded(requireNotNull(player.run).id, End.Failed)
        assertEquals(PlaybackFailure.COULD_NOT_START, failure(session))
        session.begin()
        session.onPlaybackEnded(requireNotNull(player.run).id, End.CueMismatch)
        assertEquals(PlaybackFailure.CUE_MISMATCH, failure(session))
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEnded(run.id, End.Played(run.timeline.fadeStart(1) - 0.1))
        assertEquals("ended before its last recitation", PlaybackFailure.ENDED_EARLY, failure(session))
        session.begin()
        val next = requireNotNull(player.run)
        session.onPlaybackEvent(next.id, PlaybackEvent.Playing)
        session.onPlaybackEnded(next.id, End.Failed)
        assertEquals(PlaybackFailure.INTERRUPTED, failure(session))
    }

    @Test
    fun playbackRequestsForAnotherRunAreIgnored() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.pause(run.id + 1)
        session.stop(run.id + 1)
        assertEquals(Phase.Playing(run), session.phase.value)
        assertEquals(0, player.pauses)
        session.resume(run.id)
        assertEquals("not paused", 0, player.pauses)
        session.pause(run.id)
        assertEquals(1, player.pauses)
    }

    @Test
    fun outsideRequestsActOnTheSessionTheyNameAndAreRefusedWhenAlreadySo() {
        val player = PlayerSpy()
        val session = session(player)
        assertEquals(ChantPlaybackOutcome.NOTHING_PLAYING, session.perform(ChantPlaybackAction.PAUSE, null))
        assertNull(session.nextAction)
        session.begin()
        val run = requireNotNull(player.run)
        assertEquals("still starting", ChantPlaybackOutcome.REFUSED, session.perform(ChantPlaybackAction.PAUSE, run.id))
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        assertEquals(ChantPlaybackAction.PAUSE, session.nextAction)
        assertEquals("already playing", ChantPlaybackOutcome.REFUSED, session.perform(ChantPlaybackAction.RESUME, run.id))
        assertEquals(
            "an earlier session's button", ChantPlaybackOutcome.NOTHING_PLAYING,
            session.perform(ChantPlaybackAction.PAUSE, run.id - 1),
        )
        assertEquals(0, player.pauses)
        assertEquals(ChantPlaybackOutcome.DONE, session.perform(ChantPlaybackAction.PAUSE, run.id))
        assertEquals(1, player.pauses)
        session.onPlaybackEvent(run.id, PlaybackEvent.Paused)
        assertEquals(ChantPlaybackAction.RESUME, session.nextAction)
        assertEquals("already paused", ChantPlaybackOutcome.REFUSED, session.perform(ChantPlaybackAction.PAUSE, null))
        assertEquals(ChantPlaybackOutcome.DONE, session.perform(ChantPlaybackAction.RESUME, null))
        assertEquals(1, player.resumes)
    }

    @Test
    fun anInterruptionPausesTheChantWhichStaysPaused() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEvent(run.id, PlaybackEvent.Interrupted)
        assertEquals("the player is asked to pause", 1, player.pauses)
        session.onPlaybackEvent(run.id, PlaybackEvent.Paused)
        assertEquals(Phase.Paused(run), session.phase.value)
        session.onPlaybackEvent(run.id, PlaybackEvent.Interrupted)
        assertEquals("already paused", 1, player.pauses)
        assertEquals("nothing resumes it", 0, player.resumes)

        session.resume(run.id)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.stop(run.id)
        session.onPlaybackEvent(run.id, PlaybackEvent.Interrupted)
        assertEquals("while stopping, the fade decides", Phase.Stopping(run), session.phase.value)
    }

    @Test
    fun aResumeThePlayerRefusesStaysPausedAndSaysSo() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEvent(run.id, PlaybackEvent.Paused)
        // the player decides on its own thread: the request is taken, and a refusal reported after
        assertEquals(ChantPlaybackOutcome.DONE, session.perform(ChantPlaybackAction.RESUME, run.id))
        assertEquals(1, player.resumes)
        session.onPlaybackEvent(run.id, PlaybackEvent.Refused)
        assertEquals(Phase.Paused(run, PlaybackFailure.COULD_NOT_RESUME), session.phase.value)
        assertEquals("Couldn’t resume the chant. Try again.", PlaybackFailure.COULD_NOT_RESUME.message)
        session.onPlaybackEvent(run.id, PlaybackEvent.Paused)
        assertEquals("still says so", Phase.Paused(run, PlaybackFailure.COULD_NOT_RESUME), session.phase.value)

        assertTrue(session.resume(run.id))
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        assertEquals("playing again, the failure goes", Phase.Playing(run), session.phase.value)
    }

    @Test
    fun aStartThePlayerRefusesStaysOnTheStartScreenAndSaysSo() {
        val player = PlayerSpy()
        val session = session(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Refused)
        assertEquals(PlaybackFailure.COULD_NOT_START, failure(session))
        assertEquals("the recording is let go", 1, player.stops)
        session.onPlaybackEnded(run.id, End.Stopped)
        assertEquals("its end changes nothing", PlaybackFailure.COULD_NOT_START, failure(session))
    }

    @Test
    fun theSessionsTimeIsTheRecordingsClockThenTheResultsSeconds() {
        val player = PlayerSpy()
        val session = session(player)
        session.selectTarget(Target.Finite(2))
        assertEquals(0.0, session.elapsed, 0.0)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        player.clock.value = PlaybackClock(12.5, System.nanoTime(), isAdvancing = false)
        assertEquals(12.5, session.elapsed, 0.0)
        val end = requireNotNull(run.limit).endTime
        player.clock.value = null
        session.onPlaybackEnded(run.id, End.Played(end))
        assertEquals("closing: the result's, not 0", end, session.elapsed, 0.0)
        session.returnHome()
        assertEquals(0.0, session.elapsed, 0.0)
    }

    @Test
    fun aRunEndingAMomentAfterItsEndFinishedThen() {
        val player = PlayerSpy()
        val session = session(player)
        session.selectTarget(Target.Finite(2))
        session.begin()
        val run = requireNotNull(player.run)
        val end = requireNotNull(run.limit).endTime
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEnded(run.id, End.Played(end + 0.5))
        assertEquals(NOW - 500, (session.phase.value as Phase.Closing).result.finishedAt)
    }

    @Test
    fun setupIsLoadingUntilTimingsArriveAndUnavailableWithoutThem() {
        val session = ChantSession(PlayerSpy(), shivaPreferences(MemoryPreferences()))
        assertEquals(Readiness.Loading, (session.phase.value as Phase.Setup).readiness)
        session.prepare(mapOf(Chant.AUM_NAMAH_SHIVAYA to aum), Shared.aum)
        assertTrue((session.phase.value as Phase.Setup).readiness is Readiness.Unavailable)
        session.selectChant(Chant.AUM_NAMAH_SHIVAYA)
        assertTrue((session.phase.value as Phase.Setup).readiness is Readiness.Ready)
    }

    @Test
    fun debugLaunchClosesWithItsCountOrBeginsAndJumps() {
        val closing = session(PlayerSpy())
        val launch = DebugLaunch(chant = Chant.AUM_NAMAH_SHIVAYA, closing = 3)
        closing.debugPlan(launch)
        closing.debugAutostart(launch)
        assertEquals(
            Phase.Closing(ChantSession.Result(Chant.AUM_NAMAH_SHIVAYA, 3, aum.duration(count = 3), NOW)), closing.phase.value,
        )

        val player = PlayerSpy()
        val started = session(player)
        val looping = DebugLaunch(loop = Measure.MINUTES, autostart = 15.0, flags = setOf(DebugLaunch.Flag.MUTE))
        started.debugPlan(looping)
        started.debugAutostart(looping)
        assertNull("the loop", player.run?.limit)
        assertEquals(15.0 to 0f, player.jump)

        val frozen = PlayerSpy()
        session(frozen).debugAutostart(DebugLaunch(freeze = 42.0))
        assertEquals("begun, and held at that moment", 42.0, frozen.frozenAt)
    }

    private companion object {
        /** The wall clock the sessions read. */
        const val NOW = 1_800_000_000_000L
    }

    private fun readiness(session: ChantSession): Readiness = (session.phase.value as Phase.Setup).readiness

    private fun failure(session: ChantSession): PlaybackFailure? = (readiness(session) as Readiness.Ready).failure

    private fun shivaPreferences(store: MemoryPreferences) =
        ChantPreferences(store).apply { if (result == null) chant = Chant.SHIVA_SHIVA }

    private fun session(player: PlayerSpy, store: MemoryPreferences = MemoryPreferences()) =
        ChantSession(player, shivaPreferences(store), now = { NOW }).apply {
            prepare(mapOf(Chant.SHIVA_SHIVA to shiva, Chant.AUM_NAMAH_SHIVAYA to aum), Shared.aum)
        }

    private class PlayerSpy : ChantPlayer {
        override val clock = MutableStateFlow<PlaybackClock?>(null)
        var run: ChantSession.Run? = null
        var pauses = 0
        override fun start(run: ChantSession.Run) {
            this.run = run
        }
        override fun pause() {
            pauses++
        }
        var resumes = 0
        override fun resume() {
            resumes++
        }
        var stops = 0
        override fun stop() {
            stops++
        }
        var jump: Pair<Double, Float>? = null
        override fun jump(to: Double, volume: Float) {
            jump = to to volume
        }
        var frozenAt: Double? = null
        override fun freeze(at: Double) {
            frozenAt = at
        }
    }
}
