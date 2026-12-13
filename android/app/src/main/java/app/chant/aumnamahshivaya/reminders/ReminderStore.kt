package app.chant.aumnamahshivaya.reminders

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.chant.aumnamahshivaya.session.ChantPreferences

/**
 * The daily reminder's saved state, in the app's preferences (`ChantPreferences.STORE`): whether it is on, the time it
 * is set for (7:00 until one is chosen) and whether the app has asked the listener to allow notifications. ChantReminder
 * writes the first two once the alarm is set; ReminderCenter and the receivers read them to set it again.
 */
internal class ReminderStore(private val preferences: SharedPreferences) {
    /** The time it is set for, or will be when turned on: minutes after midnight (0 through 1439). */
    val minute: Int get() = preferences.getInt(MINUTE_KEY, DEFAULT_MINUTE).coerceIn(0, 1439)

    val on: Boolean get() = preferences.getBoolean(ON_KEY, false)

    /** Whether it has asked the listener to allow notifications. */
    var asked: Boolean
        get() = preferences.getBoolean(ASKED_KEY, false)
        set(value) = preferences.edit { putBoolean(ASKED_KEY, value) }

    /** The time the reminder is on for, or null when it is off. */
    fun saved(): Int? = if (on) minute else null

    /** On, at `minute`. */
    fun saveOn(minute: Int) = preferences.edit { putBoolean(ON_KEY, true).putInt(MINUTE_KEY, minute) }

    fun saveOff() = preferences.edit { putBoolean(ON_KEY, false) }

    companion object {
        private const val MINUTE_KEY = "reminderMinute"
        private const val ON_KEY = "reminderOn"
        private const val ASKED_KEY = "reminderAsked"

        /** 7:00. */
        private const val DEFAULT_MINUTE = 420

        fun of(context: Context) =
            ReminderStore(context.getSharedPreferences(ChantPreferences.STORE, Context.MODE_PRIVATE))
    }
}
