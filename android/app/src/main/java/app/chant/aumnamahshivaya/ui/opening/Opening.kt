package app.chant.aumnamahshivaya.ui.opening

import android.animation.ValueAnimator
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.graphics.Skies
import app.chant.aumnamahshivaya.graphics.SkyContext
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.platform.isDebuggable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * How the app opens (Android only: iOS opens on its black launch screen, and its start screen's rim rises by itself).
 * The system's splash shows Aum's golden rim on black (`Theme.Shivaya.Opening`, splash_rim.png: the start screen's own
 * rim, tools/splash_rim.py). A window opened afresh hands it over to its intro (Intro), which draws the same picture in
 * the same place and brings it to life while the screen beneath loads, then opens onto it: the splash stays over the
 * window until the intro has drawn its picture there, so no frame shows anything else. A window made again (a font
 * scale, dark mode or locale change) keeps the intro under way, or has none.
 */
internal object Opening {
    /**
     * Shows the splash on `activity`, called before its `super.onCreate` with its `savedInstanceState`, and hands it
     * over to `intro` (none: the splash goes as the window draws, as the system has it).
     */
    fun install(activity: ComponentActivity, savedInstanceState: Bundle?, intro: Intro?) {
        // every time, for postSplashScreenTheme
        val splash = activity.installSplashScreen()
        // a recreation keeps a window already in use: no splash over it (before Android 12, core-splashscreen would
        // inflate one into the decor again as the listener is set)
        if (savedInstanceState != null || intro == null) return
        // held over the window until the intro has drawn (not kept on screen by the system, which would stop the
        // window drawing, and so the skies, whose TextureViews have no surface until it draws)
        splash.setOnExitAnimationListener { provider ->
            val picture = provider.picture()
            Log.i(Intro.TAG, "the splash hands over" + (picture?.let { " its picture (${it.side} px at ${it.center})" } ?: ""))
            intro.takeOver(picture, letGo = provider::remove)
        }
    }

    /**
     * Where the splash shows its picture's square: the circle every splash shows of an icon without a background,
     * centred on its icon, whatever the size of the icon's view (the circle's, from Android 12; larger before it).
     * Null if it shows none (a splash without its icon).
     */
    private fun SplashScreenViewProvider.picture(): Intro.SplashPicture? = runCatching {
        val icon = iconView
        if (icon.width == 0 || icon.height == 0 || !icon.isShown || icon.visibility != View.VISIBLE) return null
        val at = IntArray(2).also(icon::getLocationInWindow)
        Intro.SplashPicture(
            Offset(at[0] + icon.width / 2f, at[1] + icon.height / 2f),
            SPLASH_CIRCLE_DP * icon.resources.displayMetrics.density,
        )
    }.getOrNull()

    /** The circle every splash shows of an icon without a background: its picture's square (splash_rim.png). */
    private const val SPLASH_CIRCLE_DP = 192f
}

/**
 * The window's intro (Intro), kept across the activity's recreation: begun as a window opens afresh (`open`), its
 * picture read at once off the main thread, so it is there by the time the splash hands over. The rim comes alive on
 * the app's first window since its process started (a cold start) only: a window opened again in a running app (a warm
 * start, its painting made already) glides from the splash onto the screen as soon as it is there.
 */
internal class OpeningModel(application: Application) : AndroidViewModel(application) {
    var intro: Intro? = null
        private set

    // Aum's and Shiva's tunings read off the main thread as the window opens, so the start screen finds them read
    // rather than parsing their JSON as it is first composed (a cold start); once read, they are kept for the app.
    init {
        val assets = application.assets
        viewModelScope.launch(Dispatchers.IO) {
            AumTuning.current(assets)
            KailashTuning.current(assets)
        }
    }

    /**
     * Begins the intro of a window opened afresh, at the system's animator duration scale, and the start screen's
     * painting with it (every launch opens on Aum's: ChantPreferences.chant): its context and textures made from now on,
     * in parallel with the service and the screens, rather than once its sky is first composed. The intro waits for its
     * first frame.
     */
    fun open(): Intro {
        val application = getApplication<Application>()
        // as the skies' views find it (SkyView), before the painting's programs are built
        if (application.isDebuggable) {
            SkyContext.build = SkyContext.Build.DEBUGGABLE
        }
        Skies.prepare(Chant.AUM_NAMAH_SHIVAYA, application)
        val resources = application.resources
        val cold = !opened
        opened = true
        return Intro(
            pace = animatorDurationScale(application),
            entrance = cold,
            firstFramesBefore = SkyView.firstFrames.value,
            scope = viewModelScope,
            load = { IntroPictures.load(resources) },
        ).also { intro = it }
    }

    private companion object {
        /** Whether a window has opened since the app's process started: every one after the first is a warm start. */
        var opened = false

        /** The system's animator duration scale (Developer options, or "Remove animations": 0). */
        fun animatorDurationScale(context: Context): Double =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ValueAnimator.getDurationScale().toDouble()
            } else {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f).toDouble()
            }
    }
}
