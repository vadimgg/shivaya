package app.chant.aumnamahshivaya.ui.opening

import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.SkyView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * The app's intro (Android only: iOS opens on its black launch screen, and its start screen's rim rises by itself): the
 * system's splash shows Aum's golden rim on black (splash_rim.png, the start screen's own rim: tools/splash_rim.py), and
 * as the window takes over from it (Opening), the same picture comes alive in the window's own layer (IntroOverlay),
 * breathes while the screen beneath loads, and opens onto it: over Aum's start screen it glides and grows onto the
 * screen's own rim as the screen's lines come in around it, and the live rim takes over from the picture; over any
 * other screen its light rises away as the screen fades in. Its times are IntroTimeline's, at the system's animator
 * duration scale (`pace`; 0, "Remove animations", leaves one short crossfade).
 *
 * The screen beneath loads in parallel, off the main thread where it can (the service's timings, the sky's textures):
 * it is ready once its sky has drawn its first frame (SkyView.firstFrames grows past `firstFramesBefore`), or after
 * READY_WAIT whatever its sky does, so a sky that can't draw never keeps the screen away. Until then the start screen
 * holds its sky still and unseen and its lines away (`holdsSky`, `skyShown`, `lineAway`), so nothing shows before its
 * time; its rim is fully risen as the picture gives way, and its first drop follows (`openedAt`; ChantSwitch.openedAt).
 *
 * One per window opened afresh, kept across the activity's recreation (OpeningModel), so a configuration change in the
 * middle carries on with it; the rim comes alive on a cold start only (`entrance`). Its state is Compose state, read
 * where it is drawn. Leaving the app in the middle (`skip`) ends it, so coming back shows the screen as it stands. Used
 * on the main thread.
 */
@Stable
internal class Intro(
    /** The system's animator duration scale: the intro's clock runs at 1 / pace; 0 is "Remove animations". */
    private val pace: Double,
    /**
     * Whether the rim comes alive before it opens onto the screen: a cold start's intro. Without (a warm start, the
     * screen there at once), it keeps the splash's look and glides onto the screen as soon as the screen is ready.
     */
    val entrance: Boolean,
    /** How many first frames the skies had shown as the window opened (SkyView.firstFrames). */
    private val firstFramesBefore: Int,
    scope: CoroutineScope,
    /** The pictures, read and made off the main thread (IntroPictures.load). */
    load: () -> IntroPictures?,
) {
    /** Where the splash showed its picture's square: its centre and side on the window, px. */
    data class SplashPicture(val center: Offset, val side: Float)

    /** The screen beneath as the intro leaves: a start screen (of a chant), or any other (a session's, the end's). */
    sealed interface Screen {
        data class Start(val chant: Chant) : Screen
        data object Other : Screen
    }

    /**
     * How the intro opens onto the screen: its picture landing on the start screen's rim (`center`, `side`: where the
     * start screen draws the picture's square, px), or its light rising away as the screen fades in (`holds`: a start
     * screen, holding its sky and lines for the intro).
     */
    sealed interface Landing {
        data class Rim(val center: Offset, val side: Float) : Landing
        data class Fade(val holds: Boolean) : Landing
    }

    /** The intro's leaving: when (on its timeline), onto what, and from what glow, changing how fast (per second). */
    data class Leaving(val at: Double, val landing: Landing, val glow: Double, val slope: Double)

    /** "Remove animations": no entrance, no breathing; one crossfade once the screen is ready. */
    val reduced: Boolean = pace <= 0.0

    /** Seconds on the clock for a second of the timeline. */
    private val secondsPerTime = if (reduced) 1.0 else pace

    /** The display's frame time (frameSeconds), renewed by the overlay on each frame while the intro runs. */
    var now by mutableDoubleStateOf(frameSeconds())
        internal set

    /** The picture and its glow, once read (null before, and after the intro has ended). */
    var pictures by mutableStateOf<IntroPictures?>(null)
        private set

    /** Where the splash showed its picture, once it has handed over (the window's centre is assumed before). */
    var splash by mutableStateOf<SplashPicture?>(null)
        private set

    /** Whether the splash has handed over to the window (or the window opened without one). */
    private var handedOver by mutableStateOf(false)

    /** Since when (frameSeconds) the intro has played, once it has taken over with its picture; null before. */
    var startedAt by mutableStateOf<Double?>(null)
        private set

    /** Whether the picture fades in as the rim takes in light: the splash showed none (a splash without its icon). */
    var fadesIn = false
        private set

    /** The intro's leaving, decided as soon as the screen beneath is ready (null until then). */
    var leaving by mutableStateOf<Leaving?>(null)
        private set

    /** Whether the intro has ended: the screen stands as it always does, and the intro's layer has gone. */
    var isDone by mutableStateOf(false)
        private set

    /** The system's splash, kept over the window until the intro has drawn its picture there (then let go). */
    private var splashView: (() -> Unit)? = null

    /** The picture couldn't be read: there is no intro, the screen shows at once. */
    private var failed by mutableStateOf(false)

    init {
        val read = scope.async(Dispatchers.Default) { load() }
        scope.launch {
            val loaded = read.await()
            if (isDone) return@launch
            if (loaded == null) failed = true
            pictures = loaded
        }
    }

    /**
     * The splash hands over (Opening): it showed its picture at `picture` (null if it showed none) and is let go with
     * `letGo` once the intro has drawn its own there. A splash handing over after the intro has begun without one goes
     * at once.
     */
    fun takeOver(picture: SplashPicture?, letGo: () -> Unit) {
        if (handedOver || isDone) return letGo()
        splash = picture
        fadesIn = picture == null
        splashView = letGo
        handedOver = true
    }

    /** No splash has handed over (a launch without one, a recreation before it came): the intro begins on its own. */
    fun beginWithoutSplash() {
        if (handedOver || isDone) return
        handedOver = true
    }

    /** The intro's picture has been drawn in the window: the splash over it can go. */
    fun pictureShown() {
        splashView?.invoke()
        splashView = null
    }

    /** Seconds on the intro's timeline at `at` (frameSeconds), from when it began (0 before). */
    fun time(at: Double = now): Double = startedAt?.let { (at - it) / secondsPerTime } ?: 0.0

    /** Seconds since the intro left at `at` (frameSeconds), on its timeline; negative before, null until decided. */
    fun sinceLeaving(at: Double = now): Double? = leaving?.let { time(at) - it.at }

    /** The start screen's sky stays still until the intro has decided to leave (its frames are wasted unseen). */
    val holdsSky: Boolean get() = !isDone && leaving == null

    /**
     * When the start screen's rim is fully risen, its first drop following (frameSeconds): as the live rim has taken
     * over from the picture, or as the screen has faded in. Null until the intro has decided to leave.
     */
    val openedAt: Double?
        get() {
            val leaving = leaving ?: return null
            val start = startedAt ?: return null
            val risen = when {
                reduced -> IntroTimeline.REDUCED_FADE
                leaving.landing is Landing.Rim -> IntroTimeline.CROSSFADE_AT + IntroTimeline.CROSSFADE
                else -> IntroTimeline.SCREEN_FADE_AT + IntroTimeline.SCREEN_FADE
            }
            return start + (leaving.at + risen) * secondsPerTime
        }

    /**
     * How much of the start screen's sky shows (its alpha): none while the intro plays, then the live rim taking over
     * from the landed picture, or the whole sky fading in. With "Remove animations", all of it beneath the crossfade.
     */
    fun skyShown(): Float {
        if (isDone) return 1f
        val leaving = leaving ?: return 0f
        if (reduced) return 1f
        val since = time() - leaving.at
        return when (leaving.landing) {
            is Landing.Rim -> IntroTimeline.crossfade(since)
            is Landing.Fade -> IntroTimeline.screenFade(since)
        }.toFloat()
    }

    /** How far a start screen's line still is from its place (SettingsMotion's dissolve: 1 away, 0 in place). */
    fun lineAway(line: IntroLine): Float {
        if (isDone) return 0f
        val leaving = leaving ?: return 1f
        if (reduced) return 0f
        return IntroTimeline.lineAway(line, time() - leaving.at).toFloat()
    }

    /**
     * Runs the intro from the window's composition: once the splash has handed over and the picture is read, it plays;
     * once the screen beneath is ready (its sky drawn, or at most READY_WAIT after the intro began, with a screen to
     * show), it decides where and when to leave (`landing`, for the screen there then and whether its sky has drawn),
     * and ends once it has left. Started again with the window's composition, it carries on from where it is.
     */
    suspend fun run(screen: () -> Screen?, landing: (Screen, skyShown: Boolean) -> Landing) {
        if (isDone) return
        snapshotFlow { handedOver && (pictures != null || failed) }.first { it }
        if (failed) return end("the splash's picture can't be read: the screen shows at once")
        if (startedAt == null) {
            // the screens composed and drawn first, with the splash's look still: the main thread's busiest moment,
            // where it can't stutter anything
            withTimeoutOrNull(SCREEN_WAIT) {
                snapshotFlow { screen() }.first { it != null }
                repeat(2) { withFrameNanos {} }
            }
        }
        val start = startedAt ?: frameSeconds().also {
            startedAt = it
            Log.i(TAG, "the intro takes over from the splash (pace $pace${if (entrance) "" else ", a warm start"}" +
                "${if (fadesIn) ", its picture fading in" else ""})")
        }
        if (leaving == null) {
            val waited = (frameSeconds() - start).seconds
            val shown = withTimeoutOrNull(READY_WAIT - waited) {
                SkyView.firstFrames.first { it > firstFramesBefore }
            } != null
            val beneath = snapshotFlow { screen() }.first { it != null }!!
            val ready = time(frameSeconds())
            val alive = entrance && !reduced
            val at = if (alive) IntroTimeline.leavesAt(ready) else ready
            val onto = landing(beneath, shown)
            leaving = Leaving(
                at, onto,
                glow = if (alive) IntroTimeline.glow(at) else 0.0,
                slope = if (alive) IntroTimeline.glowSlope(at) else 0.0,
            )
            Log.i(TAG, "the screen is ready ${"%.2f".format(ready)} s in (${if (shown) "its sky drawn" else "no sky yet"}): " +
                "the intro leaves at ${"%.2f".format(at)} s onto $onto")
        }
        val leaving = checkNotNull(leaving)
        val length = if (reduced) IntroTimeline.REDUCED_FADE else IntroTimeline.LEAVING
        delay(maxOf(start + (leaving.at + length) * secondsPerTime - frameSeconds(), 0.0).seconds)
        end("the intro has opened onto the screen")
    }

    /** Leaving the app in the middle: the intro ends, and coming back shows the screen as it stands. */
    fun skip() {
        if (!isDone) end("the app has left the screen: the intro ends")
    }

    /** Waits for the intro to end: work that would compete with it waits (preparing Settings, the other painting). */
    suspend fun awaitDone() {
        snapshotFlow { isDone }.first { it }
    }

    private fun end(why: String) {
        pictureShown()
        isDone = true
        pictures = null
        Log.i(TAG, why)
    }

    companion object {
        const val TAG = "Opening"

        /** The longest the intro waits for the screen's sky: past it, the screen comes in, its sky following when it can. */
        val READY_WAIT = 6.seconds

        /** The longest the intro waits, still, for the screens to be composed before it comes alive. */
        val SCREEN_WAIT = 1.seconds
    }
}
