package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.session.ChantPlayer.End
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.testing.MemoryPreferences
import app.chant.aumnamahshivaya.testing.PlayerSpy
import app.chant.aumnamahshivaya.testing.SESSION_NOW
import app.chant.aumnamahshivaya.testing.failure
import app.chant.aumnamahshivaya.testing.readiness
import app.chant.aumnamahshivaya.testing.sessionWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The run's life, from Begin to Stop: pausing, resuming, interruptions, and the requests a run answers or refuses. */
class ChantSessionRunTest {
    @Test
    fun beginCapturesThePlanAndCompletedRunProducesAResult() {
        val player = PlayerSpy()
        val store = MemoryPreferences()
        val session = sessionWith(player, store)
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
        assertEquals(Phase.Closing(ChantSession.Result(Chant.SHIVA_SHIVA, 2, 45.0, SESSION_NOW)), session.phase.value)

        val restored = sessionWith(PlayerSpy(), store)
        assertEquals("the result is kept until Return", session.phase.value, restored.phase.value)
        restored.returnHome()
        assertTrue(restored.phase.value is Phase.Setup)
        assertNull(ChantPreferences(store).result)
    }

    @Test
    fun aStopReturnsToTheStartWithNoWordWhetherPausedOrStarting() {
        val player = PlayerSpy()
        val session = sessionWith(player)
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
        val session = sessionWith(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Interrupted)
        assertEquals(1, player.pauses)
        assertEquals(Phase.Starting(run), session.phase.value)
    }

    @Test
    fun manualStopWinsOverNaturalEndAndOldCallbacksCannotFinishANewRun() {
        val player = PlayerSpy()
        val session = sessionWith(player)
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
    fun playbackRequestsForAnotherRunAreIgnored() {
        val player = PlayerSpy()
        val session = sessionWith(player)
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
        val session = sessionWith(player)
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
        val session = sessionWith(player)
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
        val session = sessionWith(player)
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
        val session = sessionWith(player)
        session.begin()
        val run = requireNotNull(player.run)
        session.onPlaybackEvent(run.id, PlaybackEvent.Refused)
        assertEquals(PlaybackFailure.COULD_NOT_START, failure(session))
        assertEquals("the recording is let go", 1, player.stops)
        session.onPlaybackEnded(run.id, End.Stopped)
        assertEquals("its end changes nothing", PlaybackFailure.COULD_NOT_START, failure(session))
    }
}
