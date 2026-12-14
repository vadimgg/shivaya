package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.session.SessionPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recording's reckoning of the session's time: when it has reached its end, and how much it has played. */
class ChantRecordingTest {
    /** Two rounds: the last fade from 40 s to 50 s. */
    private val limit = SessionPlan.Limit(count = 2, endTime = 50.0, fadeAt = 40.0)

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
