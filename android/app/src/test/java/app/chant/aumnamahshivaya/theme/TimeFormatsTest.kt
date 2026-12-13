package app.chant.aumnamahshivaya.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** The lengths of time as the screens write them, as iOS's formatMinutes and Duration formats write them. */
class TimeFormatsTest {
    @Test
    fun formatMinutesInWholeMinutes() {
        assertEquals("under a minute", formatMinutes(0.0))
        assertEquals("under a minute", formatMinutes(29.9))
        assertEquals("1 min", formatMinutes(30.0))              // half a minute rounds up
        assertEquals("25 min", formatMinutes(25 * 60.0))
        assertEquals("1 h", formatMinutes(59.5 * 60))           // rounds to the hour
        assertEquals("1 h 40 min", formatMinutes(100 * 60.0))
        assertEquals("2 h", formatMinutes(120 * 60.0))
    }

    @Test
    fun clockWithItsHoursAlwaysAsIOSHourMinuteSecond() {
        assertEquals("0:00:00", clock(0, Hours.ALWAYS))
        assertEquals("0:01:05", clock(65, Hours.ALWAYS))
        assertEquals("0:05:23", clock(323, Hours.ALWAYS))
        assertEquals("1:02:05", clock(3_725, Hours.ALWAYS))
    }

    @Test
    fun clockWithItsHoursWhenNeeded() {
        assertEquals("0:00", clock(0, Hours.WHEN_NEEDED))
        assertEquals("28:14", clock(28 * 60 + 14L, Hours.WHEN_NEEDED))
        assertEquals("1:04:12", clock(3_852, Hours.WHEN_NEEDED))
    }

    @Test
    fun twoDigitsPadsToTwo() {
        assertEquals("07", twoDigits(7))
        assertEquals("00", twoDigits(0))
        assertEquals("23", twoDigits(23))
    }

    @Test
    fun spokenDurationLeavesOutEmptyUnits() {
        assertEquals("0 sec", spokenDuration(0))
        assertEquals("1 min, 5 sec", spokenDuration(65))
        assertEquals("1 hr", spokenDuration(3_600))
        assertEquals("1 hr, 2 min, 5 sec", spokenDuration(3_725))
    }
}
