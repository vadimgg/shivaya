package app.chant.aumnamahshivaya

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.debug.DebugLaunch
import app.chant.aumnamahshivaya.debug.applyDebugAutostart
import app.chant.aumnamahshivaya.platform.AppEntry
import app.chant.aumnamahshivaya.platform.AppStore
import app.chant.aumnamahshivaya.platform.Notifications
import app.chant.aumnamahshivaya.playback.ChantLiveActivity
import app.chant.aumnamahshivaya.playback.Media3ChantPlayer
import app.chant.aumnamahshivaya.playback.SystemPlayback
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The chant's home in the process, and the app's composition root (iOS's ChantApp), so playback outlives the activity:
 * it builds and owns the player, the session, the media session and the lock screen's notifications, loads the
 * timings and tunings and builds Shiva's choreography, and the activity binds it for the screens.
 */
@UnstableApi
class ChantPlaybackService : MediaSessionService() {
    /**
     * The screens' only way to the chant: the session itself, as ChantControls (its phase, the recording's clock and
     * Shiva's choreography to read, and its requests), as iOS's screens call the session; and the debug launch.
     */
    internal inner class LocalBinder : Binder(), ChantControls by chantSession {
        /** Debug: the launch's options (DebugLaunch): its chant and measure at once, the rest once the timings are loaded. */
        fun debugLaunch(launch: DebugLaunch) {
            chantSession.debugPlan(launch.chant, launch.loop)
            pendingDebugLaunch = launch
            if (assetsLoaded == AssetLoad.LOADED) applyDebugLaunch()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /** Whether the timelines and Shiva's choreography have been loaded and handed to the session. */
    private enum class AssetLoad { LOADING, LOADED }

    private var assetsLoaded = AssetLoad.LOADING
    private var pendingDebugLaunch: DebugLaunch? = null

    /**
     * The service's own work on the main thread, until it is destroyed: loading the assets (read on an IO thread) and
     * following the session for the lock screen and the notifications.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var chantPlayer: Media3ChantPlayer
    private lateinit var systemPlayback: SystemPlayback
    private lateinit var mediaSession: MediaSession
    private lateinit var chantSession: ChantSession

    /** The screens' binder, made once the session is (onCreate). */
    private lateinit var binder: LocalBinder

    /** Each chant's artwork for the lock screen (PNG bytes), read once. */
    private val artwork = mutableMapOf<Chant, ByteArray>()

    override fun onCreate() {
        super.onCreate()
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)
        player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        chantPlayer = Media3ChantPlayer(
            player, handler,
            onEvent = { id, event -> chantSession.onPlaybackEvent(id, event) },
            onEnd = { id, end -> chantSession.onPlaybackEnded(id, end) },
        )
        val preferences = ChantPreferences(getSharedPreferences(AppStore.NAME, MODE_PRIVATE))
        chantSession = ChantSession(player = chantPlayer, preferences = preferences)
        binder = LocalBinder()

        val openApp = AppEntry.LOCK_SCREEN.pendingIntent(this)
        // the media notification: the app's small icon, in its channel, named plainly ("Chant session")
        val session = Notifications.Channel.SESSION
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(session.id)
                .setChannelName(session.title)
                .setNotificationId(session.notificationId)
                .build()
                .apply { setSmallIcon(Notifications.SMALL_ICON) },
        )
        systemPlayback = SystemPlayback(player, chantSession, ::artworkBytes)
        mediaSession = MediaSession.Builder(this, systemPlayback)
            .setSessionActivity(openApp)
            .setCallback(PlaybackControls())
            .build()
        addSession(mediaSession)

        val liveActivity = ChantLiveActivity(
            this, systemPlayback, preferences,
            elapsed = { chantSession.elapsed },
            artwork = { chant -> artworkBytes(chant)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } },
            openApp = openApp,
            initial = chantSession.phase.value,
        )
        // the phase as it changes, and the clock's ticks for the rounds as they go by
        scope.launch {
            combine(chantSession.phase, chantPlayer.clock) { phase, _ -> phase }.collect(liveActivity::follow)
        }

        // read on an IO thread and handed over on the main thread, unless the service has gone meanwhile (a load that
        // fails, aum.json missing, throws on: the app can't go on without it)
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { ChantAssets.load(assets) }
            chantPlayer.loopLevels = loaded.levels
            chantSession.prepare(loaded.timelines, loaded.aum, loaded.kailash)
            assetsLoaded = AssetLoad.LOADED
            applyDebugLaunch()
        }
    }

    /** A chant's artwork, the PNG as it is (shared/icons, iOS's Live Activity's). */
    private fun artworkBytes(chant: Chant): ByteArray? = artwork.getOrPut(chant) {
        val art = when (chant) {
            Chant.AUM_NAMAH_SHIVAYA -> R.drawable.aum_art
            Chant.SHIVA_SHIVA -> R.drawable.shiva_art
        }
        resources.openRawResource(art).use { it.readBytes() }
    }

    override fun onBind(intent: Intent): IBinder? =
        if (intent.action == LOCAL_BIND) binder else super.onBind(intent)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    /** Debug: begins, jumps or closes as the launch asks (DebugAutostart), once, when the timings are loaded. */
    private fun applyDebugLaunch() {
        val launch = pendingDebugLaunch ?: return
        pendingDebugLaunch = null
        applyDebugAutostart(launch, chantSession, handler)
    }

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        chantPlayer.close()
        mediaSession.release()
        systemPlayback.release()
        player.release()
        super.onDestroy()
    }

    private class PlaybackControls : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailablePlayerCommands(SystemPlayback.COMMANDS)
            .build()
    }

    internal companion object {
        const val LOCAL_BIND = "app.chant.aumnamahshivaya.BIND_PLAYBACK"
    }
}
