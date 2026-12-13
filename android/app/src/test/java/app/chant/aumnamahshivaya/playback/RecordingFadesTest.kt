package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.session.SessionPlan
import org.junit.Assert.assertEquals
import org.junit.Test

/** The recording's fades (ChantRecording): in at the start, out after the last recitation, and away on Stop. */
class RecordingFadesTest {
    /** Two rounds: the last fade from 40 s to 50 s. */
    private val limit = SessionPlan.Limit(count = 2, endTime = 50.0, fadeAt = 40.0)

    @Test
    fun risesInOverTheFirstSeconds() {
        assertEquals(0.0, ChantRecording.volume(0.0, limit), 1e-12)
        assertEquals(0.5, ChantRecording.volume(1.25, limit), 1e-12)
        assertEquals(1.0, ChantRecording.volume(2.5, limit), 1e-12)
        assertEquals(1.0, ChantRecording.volume(20.0, limit), 1e-12)
    }

    @Test
    fun fadesOutAfterTheLastRecitation() {
        assertEquals(1.0, ChantRecording.volume(40.0, limit), 1e-12)
        assertEquals("half-way through the last fade", 0.5, ChantRecording.volume(45.0, limit), 1e-12)
        assertEquals(0.0, ChantRecording.volume(50.0, limit), 1e-12)
        assertEquals("never below silence", 0.0, ChantRecording.volume(51.0, limit), 1e-12)
    }

    @Test
    fun theLoopNeverFadesOut() {
        assertEquals(1.0, ChantRecording.volume(100_000.0, null), 1e-12)
        assertEquals(0.0, ChantRecording.volume(0.0, null), 1e-12)
    }

    @Test
    fun aStopFadesAwayFromWhereverItStood() {
        assertEquals(0.6, ChantRecording.fadingAway(0.6, 0.0), 1e-12)
        assertEquals(0.3, ChantRecording.fadingAway(0.6, 0.5), 1e-12)
        assertEquals(0.0, ChantRecording.fadingAway(0.6, 1.0), 1e-12)
        assertEquals(0.0, ChantRecording.fadingAway(0.6, 1.2), 1e-12)
    }
}
