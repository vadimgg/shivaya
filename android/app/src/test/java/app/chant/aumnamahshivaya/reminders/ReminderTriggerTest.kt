package app.chant.aumnamahshivaya.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The next time the daily reminder goes off, across midnight and the clock changes. */
class ReminderTriggerTest {
    private val london = ZoneId.of("Europe/London")

    private fun next(minute: Int, now: String) = ReminderTrigger.next(minute, Instant.parse(now), london)

    @Test
    fun laterToday() {
        assertEquals(Instant.parse("2026-12-12T07:00:00Z"), next(420, "2026-12-12T06:59:00Z"))
    }

    @Test
    fun alreadyPassedTodayGoesOffTomorrow() {
        assertEquals(Instant.parse("2026-12-13T07:00:00Z"), next(420, "2026-12-12T07:30:00Z"))
    }

    @Test
    fun exactlyNowGoesOffTomorrow() {
        assertEquals(Instant.parse("2026-12-13T07:00:00Z"), next(420, "2026-12-12T07:00:00Z"))
    }

    @Test
    fun midnight() {
        assertEquals(Instant.parse("2026-12-13T00:00:00Z"), next(0, "2026-12-12T23:59:00Z"))
        assertEquals(Instant.parse("2026-12-13T00:00:00Z"), next(0, "2026-12-12T00:00:00Z"))
        assertEquals(Instant.parse("2026-12-12T23:59:00Z"), next(1439, "2026-12-12T23:58:30Z"))
    }

    @Test
    fun keepsTheLocalTimeAcrossTheSpringChange() {
        // 29 March 2026: London's clocks go from 01:00 GMT to 02:00 BST; 07:00 is then 06:00 UTC
        assertEquals(Instant.parse("2026-03-29T06:00:00Z"), next(420, "2026-03-28T08:00:00Z"))
    }

    @Test
    fun aSkippedMinuteMovesOnByTheSkip() {
        // 01:30 doesn't happen on 29 March 2026 in London: it goes off at 02:30 BST (01:30 UTC)
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), next(90, "2026-03-28T12:00:00Z"))
    }

    @Test
    fun aRepeatedMinuteGoesOffTheFirstTime() {
        // 25 October 2026: London's clocks go back from 02:00 BST to 01:00 GMT, so 01:30 comes twice
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"), next(90, "2026-10-24T12:00:00Z"))
        // once it has gone off, the next is the following day's, not the repeat an hour later
        assertEquals(Instant.parse("2026-10-26T01:30:00Z"), next(90, "2026-10-25T00:31:00Z"))
    }

    @Test
    fun keepsTheLocalTimeAcrossTheAutumnChange() {
        assertEquals(Instant.parse("2026-10-25T07:00:00Z"), next(420, "2026-10-24T08:00:00Z"))
    }

    @Test
    fun farAheadTheStepIsAnHourBefore() {
        val at = Instant.parse("2026-12-13T07:00:00Z")
        assertEquals(Instant.parse("2026-12-13T06:00:00Z"), ReminderTrigger.step(at, Instant.parse("2026-12-12T07:00:00Z")))
    }

    @Test
    fun nearerTheStepIsAfterItsShareOfTheLead() {
        val at = Instant.parse("2026-12-13T07:00:00Z")
        // 70 minutes / 1.75 = 40 minutes
        assertEquals(Instant.parse("2026-12-13T06:30:00Z"), ReminderTrigger.step(at, Instant.parse("2026-12-13T05:50:00Z")))
    }

    @Test
    fun within80SecondsItIsTheTimeItself() {
        val at = Instant.parse("2026-12-13T07:00:00Z")
        assertEquals(at, ReminderTrigger.step(at, Instant.parse("2026-12-13T06:58:40Z")))
        assertEquals(at, ReminderTrigger.step(at, Instant.parse("2026-12-13T06:59:59Z")))
    }

    @Test
    fun everyStepGoesOffByTheTimeAndTheLastWithinAMinute() {
        val at = Instant.parse("2026-12-13T07:00:00Z")
        // Android's window for a one-shot inexact alarm: 75% of its lead (none under 10 s), an hour at most
        fun latest(alarm: Instant, set: Instant): Instant {
            val lead = Duration.between(set, alarm)
            val window = if (lead < Duration.ofSeconds(10)) Duration.ZERO
            else minOf(lead.multipliedBy(3).dividedBy(4), Duration.ofHours(1))
            return alarm.plus(window)
        }
        // each step coming at its earliest is the slowest way there
        var now = Instant.parse("2026-12-12T07:00:01Z")
        var steps = 0
        while (true) {
            val alarm = ReminderTrigger.step(at, now)
            steps += 1
            if (alarm == at) {
                assertTrue("the last within a minute", !latest(alarm, now).isAfter(at.plusSeconds(60)))
                break
            }
            assertTrue("step $steps goes off by the time", !latest(alarm, now).isAfter(at))
            now = alarm
        }
        assertTrue("$steps steps", steps <= 8)
    }

    @Test
    fun anAlarmIsOnTimeWithinASecondOfItsTimeAndNeverAfter() {
        val at = Instant.parse("2026-12-12T07:00:00Z")
        assertTrue("early by a minute: not yet", !ReminderTrigger.arrived(at, at.minusSeconds(60)))
        assertTrue("early by 1.5 s: not yet", !ReminderTrigger.arrived(at, at.minusMillis(1_500)))
        assertTrue("early by a second: on time", ReminderTrigger.arrived(at, at.minusSeconds(1)))
        assertTrue(ReminderTrigger.arrived(at, at))
        assertTrue("late", ReminderTrigger.arrived(at, at.plusSeconds(90)))
    }
}
