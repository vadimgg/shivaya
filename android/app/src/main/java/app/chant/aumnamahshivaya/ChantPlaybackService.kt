package app.chant.aumnamahshivaya

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.playback.ChantLiveActivity
import app.chant.aumnamahshivaya.playback.LoopLevel
import app.chant.aumnamahshivaya.playback.Media3ChantPlayer
import app.chant.aumnamahshivaya.playback.Notifications
import app.chant.aumnamahshivaya.playback.PLAYBACK_LOG
import app.chant.aumnamahshivaya.playback.PlaybackClock
import app.chant.aumnamahshivaya.playback.SystemPlayback
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionPlan
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The chant's home in the process, and the app's composition root (iOS's ChantApp), so playback outlives the activity:
 * it builds and owns the player, the session, the media session and the lock screen's notifications, loads the
 * timings and tunings and builds Shiva's choreography, and the activity binds it for the screens.
 */
@UnstableApi
class ChantPlaybackService : MediaSessionService() {
    /**
     * The screens' only way to the chant (ChantControls): the session's phase, the recording's clock and Shiva's
     * choreography to read, and requests, each forwarded to the session the service keeps private.
     */
    internal inner class LocalBinder : Binder(), ChantControls {
        override val phase: StateFlow<ChantSession.Phase> get() = chantSession.phase

        override val clock: StateFlow<PlaybackClock?> get() = chantPlayer.clock

        override val kailash: StateFlow<KailashChoreography?> = preparedKailash.asStateFlow()

        override val afterChant: ChantPreferences.AfterChant get() = chantSession.afterChant

        override val elapsed: Double get() = chantSession.elapsed

        override fun display(at: Double): SessionDisplay.Sample = chantSession.display(at)

        override fun sampleLevel(): Double = chantPlayer.sampleLevel()

        override fun limit(plan: SessionPlan, target: SessionPlan.Target): SessionPlan.Limit? =
            chantSession.limit(plan, target)

        override fun selectChant(chant: Chant) = chantSession.selectChant(chant)

        override fun selectMeasure(measure: SessionPlan.Measure) = chantSession.selectMeasure(measure)

        override fun selectTarget(target: SessionPlan.Target) = chantSession.selectTarget(target)

        override fun addChoice(count: Int) = chantSession.addChoice(count)

        override fun changeChoice(old: Int, to: Int) = chantSession.changeChoice(old, to)

        override fun removeChoice() = chantSession.removeChoice()

        override fun selectVisuals(visuals: ChantPreferences.Visuals) = chantSession.selectVisuals(visuals)

        override fun selectLengthOptions(options: ChantPreferences.LengthOptions) =
            chantSession.selectLengthOptions(options)

        override fun selectAfterChant(afterChant: ChantPreferences.AfterChant) = chantSession.selectAfterChant(afterChant)

        override fun begin() = chantSession.begin()

        override fun pause(runId: Long) {
            chantSession.pause(runId)
        }

        override fun resume(runId: Long) {
            chantSession.resume(runId)
        }

        override fun stop(runId: Long) = chantSession.stop(runId)

        override fun returnHome() = chantSession.returnHome()

        /** Debug: the launch's options (DebugLaunch): its chant and measure at once, the rest once the timings are loaded. */
        fun debugLaunch(launch: DebugLaunch) {
            chantSession.debugPlan(launch)
            pendingDebugLaunch = launch
            if (assetsLoaded == AssetLoad.LOADED) applyDebugLaunch()
        }

        /** Changes the display from the moment playback has reached. */
        override fun choose(mode: SessionDisplay.Mode) = chantSession.choose(mode)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val assetWorker = Executors.newSingleThreadExecutor()
    private val preparedKailash = MutableStateFlow<KailashChoreography?>(null)

    /** Whether the asset worker has loaded the timelines and Shiva's choreography. */
    private enum class AssetLoad { LOADING, LOADED }

    private var assetsLoaded = AssetLoad.LOADING
    private var pendingDebugLaunch: DebugLaunch? = null
    private val binder = LocalBinder()

    /** Follows the session for the lock screen and the notifications, on the main thread. */
    private val following = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var chantPlayer: Media3ChantPlayer
    private lateinit var systemPlayback: SystemPlayback
    private lateinit var mediaSession: MediaSession
    private lateinit var chantSession: ChantSession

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
        val preferences = ChantPreferences(getSharedPreferences(ChantPreferences.STORE, MODE_PRIVATE))
        chantSession = ChantSession(player = chantPlayer, preferences = preferences)

        val openApp = AppEntry.LOCK_SCREEN.pendingIntent(this)
        // the media notification: the app's small icon, in its channel, named plainly ("Chant session")
        val session = Notifications.Channel.SESSION
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(session.id)
                .setChannelName(session.title)
                .setNotificationId(session.notificationId)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) },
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
        following.launch {
            combine(chantSession.phase, chantPlayer.clock) { phase, _ -> phase }.collect(liveActivity::follow)
        }

        assetWorker.execute {
            val timelines = buildMap {
                for (chant in Chant.entries) {
                    val timeline = ChantTimeline.load(assets, chant)
                    if (timeline != null) put(chant, timeline) else Log.w(PLAYBACK_LOG, "Invalid timings for ${chant.title}")
                }
            }
            // Aum's numbers: a bundled file, which must be there (as iOS's AumTuning.current)
            val aum = AumTuning.current(assets) ?: error("aum.json missing, or malformed")
            // the voice's loudness through each loop that has it, for the sky (iOS reads the player's meter)
            val levels = Chant.entries.mapNotNull { chant -> LoopLevel.load(assets, chant)?.let { chant to it } }.toMap()
            // Shiva's choreography, once, as iOS's ChantApp builds it
            val kailash = timelines[Chant.SHIVA_SHIVA]?.let { shiva ->
                val tuning = KailashTuning.current(assets)
                if (tuning == null) Log.w(PLAYBACK_LOG, "Invalid kailash.json")
                tuning?.let { KailashChoreography(shiva, it) }
            }
            handler.post {
                if (assetWorker.isShutdown) return@post
                chantPlayer.loopLevels = levels
                chantSession.prepare(timelines, aum)
                preparedKailash.value = kailash
                assetsLoaded = AssetLoad.LOADED
                applyDebugLaunch()
            }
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

    /** Debug: begins, jumps or closes as the launch asks; once the run plays, pauses 1.5 s after, if it asks. */
    private fun applyDebugLaunch() {
        val launch = pendingDebugLaunch ?: return
        pendingDebugLaunch = null
        chantSession.debugAutostart(launch)
        val run = (chantSession.phase.value as? ChantSession.Phase.Live)?.run ?: return
        if (launch.has(DebugLaunch.Flag.PAUSED)) whenPlaying(run.id, 1_500) { chantSession.pause(run.id) }
    }

    /** Debug: `action`, `delay` ms after run `runId` begins to play (it waits while the run starts). */
    private fun whenPlaying(runId: Long, delay: Long, action: () -> Unit) {
        val phase = chantSession.phase.value as? ChantSession.Phase.Live ?: return
        if (phase.run.id != runId) return
        when (phase) {
            is ChantSession.Phase.Starting -> handler.postDelayed({ whenPlaying(runId, delay, action) }, 100)
            is ChantSession.Phase.Playing -> handler.postDelayed(action, delay)
            is ChantSession.Phase.Paused, is ChantSession.Phase.Stopping -> Unit
        }
    }

    override fun onDestroy() {
        following.cancel()
        assetWorker.shutdownNow()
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
