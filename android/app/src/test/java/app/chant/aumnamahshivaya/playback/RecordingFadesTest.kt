package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.session.SessionPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recording's fades (ChantRecording): in at the start, out after the last recitation, and away on Stop. */
class RecordingFadesTest {
    /** Two rounds: the last fade from 40 s to 50 s. */
    private val limit = SessionPlan.Limit(count = 2, endTime = 50.0, fadeAt = 40.0)

    @Test
    fun risesInOverTheFirstSeconds() {
        assertEquals(0.0, RecordingFades.volume(0.0, limit), 1e-12)
        assertEquals(0.5, RecordingFades.volume(1.25, limit), 1e-12)
        assertEquals(1.0, RecordingFades.volume(2.5, limit), 1e-12)
        assertEquals(1.0, RecordingFades.volume(20.0, limit), 1e-12)
    }

    @Test
    fun fadesOutAfterTheLastRecitation() {
        assertEquals(1.0, RecordingFades.volume(40.0, limit), 1e-12)
        assertEquals("half-way through the last fade", 0.5, RecordingFades.volume(45.0, limit), 1e-12)
        assertEquals(0.0, RecordingFades.volume(50.0, limit), 1e-12)
        assertEquals("never below silence", 0.0, RecordingFades.volume(51.0, limit), 1e-12)
    }

    @Test
    fun theLoopNeverFadesOut() {
        assertEquals(1.0, RecordingFades.volume(100_000.0, null), 1e-12)
        assertEquals(0.0, RecordingFades.volume(0.0, null), 1e-12)
    }

    @Test
    fun aStopFadesAwayFromWhereverItStood() {
        assertEquals(0.6, RecordingFades.fadingAway(0.6, 0.0), 1e-12)
        assertEquals(0.3, RecordingFades.fadingAway(0.6, 0.5), 1e-12)
        assertEquals(0.0, RecordingFades.fadingAway(0.6, 1.0), 1e-12)
        assertEquals(0.0, RecordingFades.fadingAway(0.6, 1.2), 1e-12)
    }

    @Test
    fun endsExactlyAtTheSessionsEnd() {
        assertFalse(ChantRecording.reachedEnd(49.999, limit.endTime))
        assertTrue(ChantRecording.reachedEnd(50.0, limit.endTime))
        assertTrue(ChantRecording.reachedEnd(50.001, limit.endTime))
        assertFalse("a loop has no end", ChantRecording.reachedEnd(100_000.0, null))
    }

    @Test
    fun elapsedCountsTheCompletedLoopsAndThePlayersPlace() {
        assertEquals(0.0, ChantRecording.elapsed(0, 12.5, 0), 0.0)
        assertEquals(3.25, ChantRecording.elapsed(0, 12.5, 3_250), 0.0)
        assertEquals(15.75, ChantRecording.elapsed(1, 12.5, 3_250), 0.0)
        assertEquals(40.25, ChantRecording.elapsed(3, 12.5, 2_750), 0.0)
    }
}
