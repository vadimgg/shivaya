package app.chant.aumnamahshivaya.reminders

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * When the daily reminder next goes off, and when to set its alarm on the way when it can't be exact (Android's: iOS's
 * calendar trigger works it out itself). A time the clocks skip
 * in spring is moved on by the skip (02:30 becomes 03:30); a time they pass twice in autumn goes off the first time.
 */
internal object ReminderTrigger {
    /** The first moment after `now` when the clock in `zone` reads `minute` after midnight (0 through 1439). */
    fun next(minute: Int, now: Instant, zone: ZoneId): Instant {
        val today = now.atZone(zone).toLocalDate()
        val atToday = at(minute, today, zone)
        return if (atToday.isAfter(now)) atToday else at(minute, today.plusDays(1), zone)
    }

    /**
     * When to set an inexact alarm at `now` on its way to `at`, so that it goes off by `at`: Android delivers a one-shot
     * inexact alarm within 75% of its lead after the time asked for, and within an hour. Far ahead, an hour before;
     * nearer, after 1/1.75 of the lead (so 3/7 of it is left at most), until within 80 s, when it is set for `at` itself
     * and comes within a minute of it (on the second within 10 s, which Android doesn't defer). From a day ahead, it
     * takes about seven steps.
     */
    fun step(at: Instant, now: Instant): Instant {
        val lead = Duration.between(now, at)
        if (lead <= FINAL_LEAD) return at
        val byShare = now.plusMillis((lead.toMillis() / 1.75).toLong())
        return maxOf(byShare, at.minus(MAX_DELAY))
    }

    /** Whether an alarm on its way to `at`, going off at `now`, has come to it: no more than a second short of it. */
    fun arrived(at: Instant, now: Instant): Boolean = Duration.between(now, at) <= ARRIVAL_TOLERANCE

    /** How early an alarm may come and still count as on time. */
    private val ARRIVAL_TOLERANCE: Duration = Duration.ofSeconds(1)

    /** The lead within which the alarm is set for the time itself: 75% of it is a minute. */
    val FINAL_LEAD: Duration = Duration.ofSeconds(80)

    /** The longest Android defers a one-shot inexact alarm. */
    val MAX_DELAY: Duration = Duration.ofHours(1)

    private fun at(minute: Int, day: LocalDate, zone: ZoneId): Instant =
        ZonedDateTime.of(day.atTime(minute / 60, minute % 60), zone).toInstant()
}
