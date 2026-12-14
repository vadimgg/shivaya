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
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession

/**
 * The session on the lock screen and in the notification shade, as iOS's ChantLiveActivity, following the session's
 * phases (`follow`): while it plays or is paused, the media notification, through SystemPlayback, with only what
 * changed (the rounds as they go by, pause, resume); after the chant, a notification of its own, as iOS leaves its
 * activity: the meditation timer counting up for an hour, or the chant's length and "Shanti" for a quarter of an hour,
 * unless Return takes it away first. Posting it needs the listener's permission to notify on Android 13 and later (the
 * media notification doesn't); without it, the chant leaves nothing.
 */
@UnstableApi
internal class ChantLiveActivity(
    private val display: Display,
    private val preferences: ChantPreferences,
    /** The session's time right now, in seconds. */
    private val elapsed: () -> Double,
    initial: ChantSession.Phase,
) {
    /** On the system's notifications: the media notification (SystemPlayback) and the one after the chant. */
    constructor(
        context: Context,
        system: SystemPlayback,
        preferences: ChantPreferences,
        elapsed: () -> Double,
        /** Each chant's artwork, for the notification after the chant. */
        artwork: (Chant) -> Bitmap?,
        /** Opens the app (on its session). */
        openApp: PendingIntent,
        initial: ChantSession.Phase,
    ) : this(SystemDisplay(context, system, artwork, openApp), preferences, elapsed, initial)

    /** Where the session is shown (the system's side, so the tests can put a stand-in in its place). */
    interface Display {
        /** The session under way where `state` says, its time (session seconds) read from `elapsed` when asked. */
        fun showSession(attributes: ChantActivityAttributes, state: ContentState, elapsed: () -> Double)

        fun clearSession()

        /** The session ended, lingering for `lingering` milliseconds unless taken away first. */
        fun showEnded(attributes: ChantActivityAttributes, state: ContentState, lingering: Long)

        fun clearEnded()
    }

    /** What it shows: nothing, a session under way (with what was last sent), or one that has ended and lingers. */
    private sealed interface Shown {
        data object Nothing : Shown

        data class Session(val attributes: ChantActivityAttributes, val sent: ContentState) : Shown

        data object Ended : Shown
    }

    // a closing screen kept from before keeps its notification until Return; anything else left is taken away
    private var shown: Shown = if (initial is ChantSession.Phase.Closing) Shown.Ended else Shown.Nothing

    init {
        if (shown == Shown.Nothing) display.clearEnded()
    }

    /** Shows the session where `phase` says, sending only what changed. */
    fun follow(phase: ChantSession.Phase) {
        when (phase) {
            is ChantSession.Phase.Closing -> finish(phase.result)
            is ChantSession.Phase.Setup -> end()
            is ChantSession.Phase.Live -> {
                val (attributes, state) = presented(phase, elapsed())
                val current = shown
                if (current is Shown.Session && current.attributes == attributes && current.sent == state) return
                if (current !is Shown.Session || current.attributes != attributes) end()
                shown = Shown.Session(attributes, state)
                display.showSession(attributes, state, elapsed)
            }
        }
    }

    /**
     * The chant is over: then the meditation timer counting up from its end, or its length and "Shanti", lingering
     * (an hour, or a quarter of an hour) unless Return takes it away first. Only after a session it showed: a closing
     * screen opened otherwise leaves nothing, as on iOS.
     */
    private fun finish(result: ChantSession.Result) {
        val session = shown as? Shown.Session ?: return
        shown = Shown.Ended
        display.clearSession()
        val (phase, lingering) = when (preferences.afterChant) {
            ChantPreferences.AfterChant.MEDITATION_TIMER ->
                ContentState.Phase.Meditating(result.finishedAt) to MEDITATING_MILLIS
            ChantPreferences.AfterChant.SHANTI -> ContentState.Phase.Complete(result.seconds) to COMPLETE_MILLIS
        }
        display.showEnded(session.attributes, ContentState(phase, result.count), lingering)
    }

    /** Takes it away now, under way or lingering. */
    private fun end() {
        when (shown) {
            Shown.Nothing -> return
            is Shown.Session, Shown.Ended -> {
                shown = Shown.Nothing
                display.clearSession()
                display.clearEnded()
            }
        }
    }

    companion object {
        /** How long the meditation timer stays after the chant, and the chant's length with "Shanti" (ms). */
        private const val MEDITATING_MILLIS = 3_600_000L
        private const val COMPLETE_MILLIS = 900_000L

        /**
         * What the lock screen shows of a session under way at `elapsed` seconds: playing (starting and stopping too)
         * counting down its length, or up when it loops; paused, the time left (or chanted) held still.
         */
        fun presented(phase: ChantSession.Phase.Live, elapsed: Double): Pair<ChantActivityAttributes, ContentState> {
            val run = phase.run
            val length = run.limit?.endTime
            val attributes = ChantActivityAttributes(run.chant, run.id, run.limit?.count)
            val state = when (phase) {
                is ChantSession.Phase.Paused -> ContentState.Phase.Paused(
                    clock = length?.let { (it - elapsed).coerceAtLeast(0.0) } ?: elapsed, length = length,
                )
                else -> ContentState.Phase.Chanting(length)
            }
            return attributes to ContentState(state, run.recited(elapsed))
        }
    }
}

/**
 * The session on the system's notifications: under way, the media notification, through SystemPlayback; ended, a
 * notification of its own with the chant's artwork, opening the app.
 */
@UnstableApi
private class SystemDisplay(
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
