package app.chant.aumnamahshivaya.playback

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import app.chant.aumnamahshivaya.R
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.platform.Notifications
import app.chant.aumnamahshivaya.playback.ChantActivityAttributes.ContentState

/**
 * The session on the system's notifications: under way, the media notification, through SystemPlayback; ended, a
 * notification of its own with the chant's artwork, opening the app.
 */
@UnstableApi
internal class AfterChantNotification(
    context: Context,
    private val system: SystemPlayback,
    private val artwork: (Chant) -> Bitmap?,
    private val openApp: PendingIntent,
) : ChantLiveActivity.Display {
    private val context = context.applicationContext

    override fun showSession(attributes: ChantActivityAttributes, state: ContentState, elapsed: () -> Double) =
        system.show(attributes, state, elapsed)

    override fun clearSession() = system.clear()

    override fun showEnded(attributes: ChantActivityAttributes, state: ContentState, lingering: Long) {
        val phase = state.phase
        Notifications.post(context, Notifications.Channel.AFTER_CHANT) {
            NotificationCompat.Builder(context, Notifications.Channel.AFTER_CHANT.id)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(attributes.chant.latin)
                .setContentText(state.line(attributes))
                .setLargeIcon(artwork(attributes.chant))
                .setContentIntent(openApp)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSilent(true)
                .setTimeoutAfter(lingering)
                .apply {
                    // not ongoing: the listener may swipe it away at any time, as iOS's Live Activity
                    when (phase) {
                        is ContentState.Phase.Meditating -> setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                            .setWhen(phase.since).setUsesChronometer(true).setShowWhen(true)
                        else -> setCategory(NotificationCompat.CATEGORY_STATUS).setShowWhen(false)
                    }
                }
                .build()
        }
    }

    override fun clearEnded() = Notifications.cancel(context, Notifications.Channel.AFTER_CHANT)
}
