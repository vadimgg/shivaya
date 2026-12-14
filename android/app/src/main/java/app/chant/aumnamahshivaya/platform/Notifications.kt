package app.chant.aumnamahshivaya.platform

import android.Manifest
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.chant.aumnamahshivaya.R

/**
 * The app's notifications: their channels, each with its one notification, and whether the app may post. iOS: the
 * system draws the Live Activity and presents the reminder itself.
 */
internal object Notifications {
    /** A channel, named plainly in the system's settings, and the ID of the one notification it carries. */
    enum class Channel(
        val id: String,
        @param:StringRes val title: Int,
        val importance: Int,
        val notificationId: Int,
        val badge: Boolean = true,
    ) {
        /**
         * The media notification while the chant plays or is paused: Media3's, which ChantPlaybackService gives this
         * channel and ID (Media3 makes the channel at its own importance, low).
         */
        SESSION("chant-session", R.string.session_channel, NotificationManagerCompat.IMPORTANCE_LOW, 1001),

        /**
         * After the chant (ChantLiveActivity): of the default importance, so it shows on the lock screen as the media
         * notification does (a quiet one doesn't, by default), though the notification itself is silent.
         */
        AFTER_CHANT("after-chant", R.string.after_chant_channel, NotificationManagerCompat.IMPORTANCE_DEFAULT, 2, badge = false),

        /** The daily reminder (ReminderCenter), with the channel's sound. */
        REMINDER("daily-chant-reminder", R.string.reminder_channel, NotificationManagerCompat.IMPORTANCE_DEFAULT, 1),
    }

    /** Makes `channel`, or names it again (Android keeps the listener's settings). */
    fun ensure(context: Context, channel: Channel) {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(channel.id, channel.importance)
                .setName(context.getString(channel.title))
                .setShowBadge(channel.badge)
                .build(),
        )
    }

    /**
     * The notifications' small icon: the app's own, Android's alone (its themed layer too). Not a `const`: resource IDs
     * aren't compile-time constants, and a `const` here compiled to a field its callers read through a missing getter.
     */
    val SMALL_ICON = R.drawable.ic_notification

    /** A notification in `channel` with the app's small icon, for the caller to fill in. */
    fun builder(context: Context, channel: Channel): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel.id).setSmallIcon(SMALL_ICON)

    /**
     * Whether the listener lets `channel` show: notifications on for the app and the channel not turned off. The
     * channel is made first, so that its settings (kept by Android once it has been made) can be read.
     */
    fun shown(context: Context, channel: Channel): Boolean {
        ensure(context, channel)
        val manager = NotificationManagerCompat.from(context)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannelCompat(channel.id)?.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    /**
     * Posts `channel`'s notification, built by `build` only when the app may post: notifications on for the app, and
     * the permission to notify on Android 13 and later.
     */
    fun post(context: Context, channel: Channel, build: () -> Notification) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensure(context, channel)
        manager.notify(channel.notificationId, build())
    }

    fun cancel(context: Context, channel: Channel) = NotificationManagerCompat.from(context).cancel(channel.notificationId)
}
