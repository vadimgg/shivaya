package app.chant.aumnamahshivaya.session

import app.chant.aumnamahshivaya.session.ChantPlayer.End
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.testing.PlayerSpy
import app.chant.aumnamahshivaya.testing.SESSION_NOW
import app.chant.aumnamahshivaya.testing.failure
import app.chant.aumnamahshivaya.testing.sessionWith
import org.junit.Assert.assertEquals
import org.junit.Test

/** How a run ends: its failures and their reasons, and the session's time while running and once closed. */
class ChantSessionEndTest {
    @Test
    fun failuresReturnToSetupWithTheirReason() {
        val player = PlayerSpy()
        val session = sessionWith(player)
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
    fun theSessionsTimeIsTheRecordingsClockThenTheResultsSeconds() {
        val player = PlayerSpy()
        val session = sessionWith(player)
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
        val session = sessionWith(player)
        session.selectTarget(Target.Finite(2))
        session.begin()
        val run = requireNotNull(player.run)
        val end = requireNotNull(run.limit).endTime
        session.onPlaybackEvent(run.id, PlaybackEvent.Playing)
        session.onPlaybackEnded(run.id, End.Played(end + 0.5))
        assertEquals(SESSION_NOW - 500, (session.phase.value as Phase.Closing).result.finishedAt)
    }
}
