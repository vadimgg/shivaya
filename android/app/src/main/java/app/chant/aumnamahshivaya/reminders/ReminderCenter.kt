package app.chant.aumnamahshivaya.reminders

import android.Manifest
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.chant.aumnamahshivaya.R
import app.chant.aumnamahshivaya.platform.AppEntry
import app.chant.aumnamahshivaya.platform.Notifications
import app.chant.aumnamahshivaya.reminders.ChantReminder.Answer
import app.chant.aumnamahshivaya.reminders.ChantReminder.Permission
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * The daily reminder's side of the system (iOS: UNUserNotificationCenter): the permission to notify, and an alarm that
 * goes off at the next time the reminder is set for, for ReminderReceiver to post the notification and set the next
 * day's. The alarm is exact when the app may set exact alarms (always before Android 12); otherwise it is set in steps
 * that each go off by the time, the last within a minute of it. It never asks for the exact-alarm permission. `ask`
 * asks the listener to allow notifications (Android 13 and later), through the activity.
 */
internal class ReminderCenter(
    context: Context,
    private val store: ReminderStore = ReminderStore.of(context),
    private val ask: suspend () -> Answer = { Answer.DENIED },
) : ChantReminder.Center {
    private val context = context.applicationContext

    /** Denied when notifications are off for the app or its channel once it has asked (before Android 13, at all). */
    override val permission: Permission
        get() {
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            return when {
                granted && Notifications.shown(context, Notifications.Channel.REMINDER) -> Permission.GRANTED
                !granted && !store.asked -> Permission.UNASKED
                else -> Permission.DENIED
            }
        }

    /** Asks, remembering it has unless the dialog was closed without an answer (Android will show it again). */
    override suspend fun ask(): Answer {
        store.asked = true
        return when (ask.invoke()) {
            Answer.GRANTED -> if (permission == Permission.GRANTED) Answer.GRANTED else Answer.DENIED
            Answer.DENIED -> Answer.DENIED
            Answer.DISMISSED -> {
                store.asked = false
                Answer.DISMISSED
            }
        }
    }

    override fun schedule(minute: Int) = arm(minute, Instant.now())

    override fun cancel() {
        PendingIntent.getBroadcast(
            context, ALARM_REQUEST, alarmIntent(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )?.let(alarms::cancel)
    }

    /** Sets the alarm on its way to the first time after `now` that the clock reads `minute`. */
    fun arm(minute: Int, now: Instant) {
        // made before the first post, so the listener's settings for it can be read (`permission`)
        Notifications.ensure(context, Notifications.Channel.REMINDER)
        aim(ReminderTrigger.next(minute, now, ZoneId.systemDefault()), now)
    }

    /**
     * The alarm going off on its way to `at`: short of it, it is set again a step nearer; at it (or past it), the
     * notification is posted and the next day's set.
     */
    fun arrive(at: Instant, now: Instant) {
        if (Duration.between(now, at) > ARRIVAL_TOLERANCE) {
            aim(at, now)
            return
        }
        post()
        // a minute on, so an alarm delivered a moment early can't set itself again for today
        rearm(now.plusSeconds(60))
    }

    /**
     * Sets the alarm for `at` when it may be exact; else for the step on the way to it whose delivery window ends by it
     * (ReminderTrigger.step), so it comes within a minute of the time without the exact-alarm permission: a handful of
     * allow-while-idle wakeups a day. (setWindow's shortest window, 10 minutes, isn't allowed while idle.)
     */
    private fun aim(at: Instant, now: Instant) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), alarm(at))
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ReminderTrigger.step(at, now).toEpochMilli(), alarm(at))
    }

    /** Sets the alarm again for the time saved, when the reminder is on. */
    fun rearm(now: Instant = Instant.now()) {
        store.saved()?.let { arm(it, now) }
    }

    /**
     * Posts "Time to chant", unless notifications are off or the app is in front (as iOS, which presents no reminder
     * while the app is active); a tap opens the app. A session on a locked screen still gets it, as iOS's in the
     * background does.
     */
    fun post() {
        Notifications.ensure(context, Notifications.Channel.REMINDER)
        if (permission != Permission.GRANTED || inFront()) return
        val open = AppEntry.REMINDER.pendingIntent(context)
        Notifications.post(context, Notifications.Channel.REMINDER) {
            NotificationCompat.Builder(context, Notifications.Channel.REMINDER.id)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Time to chant")
                .setContentText("Take a moment for your chant.")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        }
    }

    /** Whether one of the app's screens is in front (a session playing with the screen locked is a service's). */
    private fun inFront(): Boolean =
        ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance ==
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private val alarms: AlarmManager get() = context.getSystemService(AlarmManager::class.java)

    /** The alarm on its way to `at`, which it carries: there is one, whatever its time. */
    private fun alarm(at: Instant): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST, alarmIntent().putExtra(ReminderReceiver.AT, at.toEpochMilli()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarmIntent() = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.REMIND)

    private companion object {
        /** The alarm's request code. */
        const val ALARM_REQUEST = 0

        /** How early an alarm may come and still count as on time. */
        val ARRIVAL_TOLERANCE: Duration = Duration.ofSeconds(1)
    }
}
