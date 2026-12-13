package app.chant.aumnamahshivaya

import android.animation.TimeInterpolator
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import app.chant.aumnamahshivaya.animation.EaseInOut
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KindleRenderer
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.theme.Stage
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How the app opens (Android only: iOS opens on its black launch screen, and its start screen's rim rises by itself). The
 * system's splash shows Aum's golden rim on black (splash_rim.png: the start screen's own rim, tools/splash_rim.py) until
 * this window's sky has shown, for at most WAIT_MILLISECONDS. Then, over Aum's start screen, the rim glides and grows
 * onto the screen's own and the splash fades out, so the title and the controls come in around a rim that is already in
 * place: the screen's rim has fully risen as the splash goes, and its first drop follows (ChantSwitch.openedAt). Over any
 * other screen (Shiva's, a session's), or with no sky shown yet, the splash only fades.
 */
internal object Opening {
    /**
     * Shows the splash on `activity`, called before its `super.onCreate` with its `savedInstanceState`.
     * `showsAumAtRest` says whether the screen beneath is Aum's start screen; `handOver` is told, as the splash hands over
     * to it, when the splash will have gone (frameSeconds).
     */
    fun install(
        activity: ComponentActivity,
        savedInstanceState: Bundle?,
        showsAumAtRest: () -> Boolean,
        handOver: (Double) -> Unit,
    ) {
        // every time, for postSplashScreenTheme
        val splash = activity.installSplashScreen()
        // a recreation (dark mode, font scale, locale) keeps a window already in use: no splash over it (before
        // Android 12, core-splashscreen would inflate one into the decor again as the listener is set)
        if (savedInstanceState != null) return
        // this window's sky is the first frame shown after this one
        val before = SkyView.firstFrames.value
        // held over the screen once it is drawn (not kept on screen by the system, which would stop the window drawing,
        // and so the skies, whose TextureViews have no surface until it draws)
        splash.setOnExitAnimationListener { provider ->
            activity.lifecycleScope.launch {
                val shown = withTimeoutOrNull(WAIT_MILLISECONDS) { SkyView.firstFrames.first { it > before } } != null
                val aum = AumTuning.current(activity.assets)
                if (shown && aum != null && showsAumAtRest()) {
                    val window = activity.window.decorView
                    val rim = KindleRenderer.onScreen(aum, aum.splashRim, window.width.toDouble(),
                        window.height.toDouble(), Stage.kindleY)
                    handOver(frameSeconds() + (GLIDE_MILLISECONDS + FADE_MILLISECONDS) / 1_000.0)
                    glide(provider, rim) { fade(provider) }
                } else {
                    fade(provider)
                }
            }
        }
    }

    /** The splash's rim carried onto `rim` (its centre and side on the screen, px), then `then`. */
    private fun glide(provider: SplashScreenViewProvider, rim: Pair<Offset, Double>, then: () -> Unit) {
        val icon = provider.iconView
        val at = IntArray(2).also(icon::getLocationInWindow)
        val (center, side) = rim
        // the picture's square is the circle every splash shows, centred on its icon (tools/splash_rim.py), whatever
        // the size of the icon's view (the circle's, from Android 12; larger before it)
        val shown = SPLASH_CIRCLE_DP * icon.resources.displayMetrics.density
        val scale = (side / shown).toFloat()
        Log.i(TAG, "the splash's rim ($shown px at ${at[0] + icon.width / 2}, ${at[1] + icon.height / 2}) glides onto " +
            "$side px at $center")
        icon.animate()
            .scaleX(scale).scaleY(scale)
            .translationX(center.x - (at[0] + icon.width / 2f))
            .translationY(center.y - (at[1] + icon.height / 2f))
            .setDuration(GLIDE_MILLISECONDS).setInterpolator(easeInOut)
            .withEndAction(then)
    }

    /** The splash fading out over the screen, then gone. */
    private fun fade(provider: SplashScreenViewProvider) {
        provider.view.animate().alpha(0f).setDuration(FADE_MILLISECONDS).setInterpolator(easeInOut)
            .withEndAction(provider::remove)
    }

    private const val TAG = "Opening"

    /** The circle every splash shows of an icon without a background: its picture's square (splash_rim.png). */
    private const val SPLASH_CIRCLE_DP = 192f

    /** The longest the splash waits for the first sky: past it, the screen comes in, its sky following when it can. */
    private const val WAIT_MILLISECONDS = 5_000L

    // TODO: [tokens] The glide (1.2 s) and the fade (0.8 s) are motion values written only here: take them from
    //  Tokens.Motion like every other screen's motion, reusing existing steps (motion.session.count is 1.2,
    //  motion.session.still is 0.8) or adding one `motion.opening` pair to tokens.json, and convert to ms at the call.
    /** The rim's glide onto the start screen's, and the splash's fade after it. */
    private const val GLIDE_MILLISECONDS = 1_200L
    private const val FADE_MILLISECONDS = 800L

    /** iOS's easeInOut (Springs.kt's), for the splash's views. */
    private val easeInOut = TimeInterpolator(EaseInOut::transform)
}
