package app.chant.aumnamahshivaya.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant

/**
 * The daily reminder's alarm going off: at its time, posts the notification and sets the next day's; a step short of
 * it, sets the next step (ReminderCenter.arrive). Not exported: only the app's own
 * alarm (ReminderCenter's explicit PendingIntent) reaches it.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != REMIND) return
        ReminderCenter(context).arrive(Instant.ofEpochMilli(intent.getLongExtra(AT, 0)), Instant.now())
    }

    internal companion object {
        /** The reminder's own alarm. */
        const val REMIND = "app.chant.aumnamahshivaya.reminders.REMIND"

        /** The time the alarm is on its way to (epoch milliseconds): it may go off a step short of it. */
        const val AT = "at"
    }
}

/**
 * The system's changes that drop or misplace the reminder's alarm: when the phone starts, its clock or time zone
 * changes, the app is updated or its permission to set exact alarms changes, it sets the alarm again (when the reminder
 * is on). Exported, as the system's broadcasts need; anything else sent to it is ignored.
 */
class ReminderRestorer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED, EXACT_ALARMS_CHANGED -> ReminderCenter(context).rearm()
        }
    }

    internal companion object {
        /** AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (Android 12 and later). */
        const val EXACT_ALARMS_CHANGED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }
}
