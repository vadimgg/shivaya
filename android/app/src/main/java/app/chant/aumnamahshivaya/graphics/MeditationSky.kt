package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chant.aumnamahshivaya.chant.Playback
import kotlin.math.roundToInt

/**
 * "Shiva Shiva"'s sky: the user's picture, Kailash beneath the Milky Way, quietly alive (KailashRenderer.kt, the shaders'
 * Kailash.glsl), as iOS's MeditationSky. Its motion is slow, so 30 frames a second are enough; nothing is drawn while
 * the app isn't in front (SkyView).
 *
 * In a session, `state` supplies the chant's lighting and how alive the scenery is (1 alive … 0 held), asked for on the
 * main thread once a frame. The scenery eases to a hold at pause or in stillness. The storm follows the recording clock.
 * Not opaque: wherever the picture isn't (outside the start screen's crown reveal), what lies beneath it shows.
 */
@Composable
internal fun MeditationSky(
    framesPerSecond: Int,
    state: (() -> MeditationSky.State)?,
    stormAtlas: StormAtlas?,
    playback: Playback,
    resolution: SkyView.Resolution,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentState by rememberUpdatedState(state)
    val currentAtlas by rememberUpdatedState(stormAtlas)
    val currentRate by rememberUpdatedState(framesPerSecond)
    val coordinator = remember { MeditationSky.Coordinator() }
    AndroidView(
        factory = { context ->
            val app = context.applicationContext
            SkyView(context, lifecycle, SkyView.Opacity.TRANSLUCENT, resolution).apply {
                frame = { coordinator.frame(currentState, currentAtlas, currentRate, app) }
                released = { MeditationSky.ready()?.releaseScratch() }
                applied = coordinator::restart
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { it.playback = playback },
    )
}

/** MeditationSky's state and its pacing (iOS: MeditationSky.State and its Coordinator). */
internal object MeditationSky {
    data class State(
        val life: Double = 1.0,
        val light: KailashLight = KailashLight(),
        val reveal: KailashRenderer.Reveal? = null,
    )

    /**
     * What a held frame shows (the picture's motion stopped): it changes only as his awareness grows, by steps of
     * 1/250, or as the storm, the reveal or a gust moves, or as the storm atlas comes or goes (compared by identity).
     */
    private data class HeldFrame(
        val aware: Int,
        val shiva: Double,
        val storm: ShivaStorm?,
        val reveal: KailashRenderer.Reveal?,
        val gust: Double,
        val atlas: StormAtlas?,
    )

    /**
     * One sky's motion, on the main thread: the picture's own time, which runs only as fast as it is alive, how alive
     * it is, and the light it shows; each frame's light handed to the GL thread with its key (a HeldFrame while held,
     * so SkyView skips the frames that would show what is already there).
     */
    class Coordinator {
        private var last = 0L                   // when the last frame was asked for (nanoTime); 0 before, or after a change
        private var clock = 0.0                 // the picture's own time: it runs only as fast as it is alive
        private var life = 1.0
        private var light: KailashLight? = null

        /** The view followed a change (the app back in front, say): the picture's time goes on from the next frame. */
        fun restart() {
            last = 0L
        }

        fun frame(
            state: (() -> State)?, stormAtlas: StormAtlas?, framesPerSecond: Int, context: Context,
        ): SkyView.Frame {
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            val goal = state?.invoke() ?: State()
            val shown = advance(goal, dt)
            val key = if (life == 0.0) {
                HeldFrame((shown.aware * 250).roundToInt(), shown.shiva, shown.storm, goal.reveal, shown.gust, stormAtlas)
            } else {
                null
            }
            val clock = clock
            return SkyView.Frame(key, framesPerSecond) { width, height ->
                val renderer = made(context.assets) ?: return@Frame missing
                val drew = renderer.draw(width, height, clock, shown, stormAtlas, goal.reveal, bottomShade = 0.5f)
                if (drew) SkyView.Drawn.DRAWN else SkyView.Drawn.FAILED
            }
        }

        /**
         * The motion eases toward how alive it should be (~1 s to settle), and its time never runs backwards; the light
         * eases too while it moves, and is taken as it is while held.
         */
        private fun advance(goal: State, dt: Double): KailashLight {
            life += (goal.life - life) * minOf(dt / 0.35, 1.0)
            if (goal.life <= 0 && life < 0.003) life = 0.0
            clock += dt * life
            val previous = light ?: goal.light
            val ease = if (light == null || life == 0.0) 1.0 else minOf(dt / 0.3, 1.0)
            val shown = previous.copy(
                aware = previous.aware + (goal.light.aware - previous.aware) * ease,
                shiva = previous.shiva + (goal.light.shiva - previous.shiva) * ease,
                storm = goal.light.storm,
                gust = goal.light.gust,
            )
            light = shown
            return shown
        }
    }

    // ---- One renderer, its textures loaded once (iOS's MeditationSky.renderer)

    private val renderer = GlOnce<KailashRenderer>()

    /** Starts preparing the next chant's painting as its transition begins. */
    fun prepare(context: Context) {
        val assets = context.applicationContext.assets
        SkyContext.run { if (SkyContext.prepare()) made(assets) }
    }

    /** What a frame comes to while there is no renderer: waiting while it is made, failed if it couldn't be. */
    private val missing: SkyView.Drawn get() = renderer.missing

    /**
     * The renderer, asked for on the sky's GL thread the first time a sky draws: its layers are decoded off that thread,
     * then uploaded on it; if it can't be made, Kailash's skies stay black. Used on that thread only.
     */
    private fun made(assets: AssetManager): KailashRenderer? = renderer.load(
        "Kailash's renderer",
        prepare = { KailashRenderer.prepare(assets) },
        make = { parts -> KailashRenderer.create(assets, parts) },
    )

    /** The renderer if it has been made (on the GL thread). */
    fun ready(): KailashRenderer? = renderer.ready
}

/**
 * The picture as a screen's backdrop (iOS: ShivaBackdrop): the sky, shaded a little toward the bottom, where the controls
 * and the count are written over the clouds, beneath a veil (`veil`, 0 … 1, read as it is drawn, so a fade draws the
 * veil again without composing the sky).
 */
@Composable
internal fun ShivaBackdrop(
    veil: () -> Float = { 0f },
    framesPerSecond: Int = 30,
    storm: ShivaBackdrop.Storm = ShivaBackdrop.Storm.PAINTED,
    playback: Playback = Playback.PLAYING,
    resolution: SkyView.Resolution = SkyView.Resolution.ARTWORK,
    state: (() -> MeditationSky.State)? = null,
) {
    val stormAtlas = rememberStormAtlas(hold = storm == ShivaBackdrop.Storm.BAKED)
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        MeditationSky(framesPerSecond, state, stormAtlas, playback, resolution)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil() }.background(Color.Black))
    }
}

internal object ShivaBackdrop {
    /** The snow: as painted, or with the storm baked in Blender (its atlas held while this shows: the session's). */
    enum class Storm { PAINTED, BAKED }
}
