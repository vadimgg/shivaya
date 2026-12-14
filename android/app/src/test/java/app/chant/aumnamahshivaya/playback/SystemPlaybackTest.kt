package app.chant.aumnamahshivaya.playback

import androidx.media3.common.C
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the system's media controls are told of a session: its duration and place, not the loop file's. */
class SystemPlaybackTest {
    @Test
    fun theSystemsProgressIsTheSessionsNotTheLoopFiles() {
        assertEquals(1_800_000_000L, SystemPlayback.durationUs(1_800.0))
        assertEquals("looping: no duration", C.TIME_UNSET, SystemPlayback.durationUs(null))
        assertEquals("past the loop file's 134 s", 400_250L, SystemPlayback.positionMs(400.25, 1_800.0))
        assertEquals("within its length", 1_800_000L, SystemPlayback.positionMs(1_801.0, 1_800.0))
        assertEquals(5_000_000L, SystemPlayback.positionMs(5_000.0, null))
        assertEquals(0L, SystemPlayback.positionMs(-1.0, null))
        assertEquals(1_800.0, SystemPlayback.length(Phase.Paused(3.0, 1_800.0)))
        assertNull(SystemPlayback.length(Phase.Complete(3.0)))
    }
}
