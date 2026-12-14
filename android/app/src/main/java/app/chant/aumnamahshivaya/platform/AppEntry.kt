package app.chant.aumnamahshivaya.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * The ways back into the app from outside it, each a PendingIntent to the one window with its own request code (its
 * ordinal), so no two are ever the same PendingIntent, as their intents compare equal. A running window is brought to
 * the front as it is (single top), never made again. It names the window (MainActivity) by its class name, as
 * platform sits below the app's entry point; the intent is the same component-only one `Intent(context,
 * MainActivity::class.java)` makes, and the manifest keeps the name through R8.
 */
internal enum class AppEntry {
    /** The lock screen's: the media session's activity and the notification after the chant. */
    LOCK_SCREEN,

    /** The daily reminder's notification (ReminderCenter). */
    REMINDER;

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, ordinal,
        Intent().setClassName(context, ACTIVITY).setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
        ),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val ACTIVITY = "app.chant.aumnamahshivaya.MainActivity"
    }
}
