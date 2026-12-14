package app.chant.aumnamahshivaya

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.util.UnstableApi
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.theme.DesignScale

/**
 * The ways back into the app from outside it, each a PendingIntent to the one window with its own request code (its
 * ordinal), so no two are ever the same PendingIntent, as their intents compare equal. A running window is brought to
 * the front as it is (single top), never made again.
 */
internal enum class AppEntry {
    /** The lock screen's: the media session's activity and the notification after the chant. */
    LOCK_SCREEN,

    /** The daily reminder's notification (ReminderCenter). */
    REMINDER;

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, ordinal,
        Intent(context, MainActivity::class.java).setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
        ),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** The app's one window (iOS: ChantApp's WindowGroup): full screen, its screens reaching the playback service. */
class MainActivity : ComponentActivity() {
    /** The service's binding, kept across the activity's recreation (a font scale, a dark mode or a window change). */
    private val binding: PlaybackBinding by viewModels()

    /**
     * Debug: a launch the screens follow: the start screen opens Settings or the count panel, until it has (DebugLaunch's
     * `settings`, `counts`); each session's screen shows its controls or dims (`controls`, `dim`).
     */
    private var screensLaunch: DebugLaunch? by mutableStateOf(null)

    /**
     * When the splash, gliding its rim onto Aum's start screen's, will have gone (Opening; frameSeconds), until the start
     * screen has taken it: Compose state, so a start screen composed after the handoff still reads it, and taken once, so
     * a later one (after a session) doesn't.
     */
    private var opening: Double? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        Opening.install(
            this, savedInstanceState,
            showsAumAtRest = {
                val setup = binding.binder?.phase?.value as? ChantSession.Phase.Setup
                setup?.plan?.chant == Chant.AUM_NAMAH_SHIVAYA
            },
            handOver = { opening = it },
        )
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideSystemBars()
        if (savedInstanceState == null) DebugLaunch.read(this, intent)?.let(::requestDebugLaunch)
        setContent {
            // laid out on the iPhone's width, scaled to the window (DesignScale)
            DesignScale {
                RootScreen(binding.binder, opening, openingTaken = { opening = null }, screensLaunch) {
                    screensLaunch = screensLaunch?.followedByStartScreen()
                }
            }
        }
    }

    // A launch can reach the running activity (`am start -f 0x20000000`: single top, without -S)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DebugLaunch.read(this, intent)?.let(::requestDebugLaunch)
    }

    /** Debug: hands the launch's options to the service, and to the screens when the start or session screen follows it. */
    private fun requestDebugLaunch(launch: DebugLaunch) {
        if (launch.forStartScreen || launch.forSessionScreen) screensLaunch = launch
        binding.debugLaunch(launch)
    }

    /** The system bars stay hidden, shown for a moment by a swipe from the edge. */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/**
 * The window's binding to the playback service, bound with the application's context for as long as the window lasts,
 * the activity's recreations included, so the service keeps its client (and its session, player and timings) while a
 * configuration change makes the activity again; let go when the window goes for good. Its screens and what they hold
 * stay composed while the app is in the background (as iOS's stay), the skies stopping on their own while the activity
 * isn't resumed (SkyView).
 */
@OptIn(UnstableApi::class)
internal class PlaybackBinding(application: Application) : AndroidViewModel(application) {
    /** The playback service, as the window holds it: not bound, binding, or connected through its binder. */
    private sealed interface Connection {
        data object Unbound : Connection
        data object Binding : Connection
        data class Connected(val binder: ChantPlaybackService.LocalBinder) : Connection
    }

    /** Compose state: the screens appear once connected. */
    private var connection: Connection by mutableStateOf(Connection.Unbound)

    /** Debug: the launch's options, handed to the service once connected (DebugLaunch). */
    private var debugLaunch: DebugLaunch? = null

    /** The service's binder, once connected (null before, or while the system connects again). */
    val binder: ChantPlaybackService.LocalBinder? get() = (connection as? Connection.Connected)?.binder

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (connection != Connection.Binding) return
            val binder = service as ChantPlaybackService.LocalBinder
            // the launch's chant before the screens appear, so the start screen first shows it (as iOS's)
            debugLaunch?.let(binder::debugLaunch)
            debugLaunch = null
            connection = Connection.Connected(binder)
        }

        // The system will connect again: until then, nothing reaches the service.
        override fun onServiceDisconnected(name: ComponentName) {
            if (connection is Connection.Connected) connection = Connection.Binding
        }
    }

    init {
        val service = Intent(application, ChantPlaybackService::class.java).setAction(ChantPlaybackService.LOCAL_BIND)
        if (application.bindService(service, serviceConnection, Context.BIND_AUTO_CREATE)) connection = Connection.Binding
    }

    /** Debug: hands the launch's options to the service, or keeps them until it is connected. */
    fun debugLaunch(launch: DebugLaunch) {
        when (val current = connection) {
            is Connection.Connected -> {
                current.binder.debugLaunch(launch)
                debugLaunch = null
            }
            Connection.Unbound, Connection.Binding -> debugLaunch = launch
        }
    }

    override fun onCleared() {
        if (connection != Connection.Unbound) getApplication<Application>().unbindService(serviceConnection)
        connection = Connection.Unbound
    }
}
