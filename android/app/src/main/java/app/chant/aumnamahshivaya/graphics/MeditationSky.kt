package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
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
    stormAtlas: KailashRenderer.StormAtlas?,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentState by rememberUpdatedState(state)
    val currentAtlas by rememberUpdatedState(stormAtlas)
    val currentRate by rememberUpdatedState(framesPerSecond)
    val coordinator = remember { MeditationSky.Coordinator() }
    AndroidView(
        factory = { context ->
            val app = context.applicationContext
            SkyView(context, lifecycle, SkyView.Opacity.TRANSLUCENT, SkyView.Resolution.ARTWORK).apply {
                frame = { coordinator.frame(currentState, currentAtlas, currentRate, app) }
                released = { MeditationSky.ready()?.releaseScratch() }
                applied = coordinator::restart
            }
        },
        modifier = Modifier.fillMaxSize(),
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
        val atlas: KailashRenderer.StormAtlas?,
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
            state: (() -> State)?, stormAtlas: KailashRenderer.StormAtlas?, framesPerSecond: Int, context: Context,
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

    /**
     * Starts making the renderer ahead of its first frame (iOS: MeditationSky.renderer, made as its view is), so the
     * first change to Shiva reveals Kailash through the crown from its first frame rather than once its layers load:
     * Aum's start screen asks for it once Kindle's renderer has settled (KindleSky.settled).
     */
    fun prepare(context: Context) {
        val assets = context.applicationContext.assets
        SkyContext.run { if (SkyContext.prepare()) made(assets) }
    }

    /** Returns once the renderer has been made, or couldn't be (at once if it has). */
    suspend fun settled() = renderer.settled()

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
    state: (() -> MeditationSky.State)? = null,
) {
    val stormAtlas = rememberStormAtlas(hold = storm == ShivaBackdrop.Storm.BAKED)
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        MeditationSky(framesPerSecond, state, stormAtlas)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil() }.background(Color.Black))
    }
}

internal object ShivaBackdrop {
    /** The snow: as painted, or with the storm baked in Blender (its atlas held while this shows: the session's). */
    enum class Storm { PAINTED, BAKED }
}

/**
 * Shiva's storm atlas while `hold` (iOS: a view's state holding StormAtlasStore's atlas): loaded if no screen holds it
 * yet, and held for as long as the calling screen shows, or until `hold` turns false; null until it has loaded (or if
 * it can't be).
 */
@Composable
internal fun rememberStormAtlas(hold: Boolean): KailashRenderer.StormAtlas? {
    val context = LocalContext.current.applicationContext
    val atlas by produceState<KailashRenderer.StormAtlas?>(null, hold) {
        value = null
        if (!hold) return@produceState
        val atlas = StormAtlasStore.atlas(context) ?: return@produceState
        value = atlas
        try {
            awaitCancellation()
        } finally {
            StormAtlasStore.letGo()
        }
    }
    return atlas
}

/**
 * Shiva's storm atlas (about 65 MB of GPU memory with its colour planes), loaded when a screen asks for it and kept only
 * while one holds it: Shiva's start screen (readying its session) and the session itself. An Aum Namah Shivaya session
 * lets it go. Used on the main thread. Each plane is streamed into its texture a row of tiles at a time: its storage
 * made on the GL thread, each band decoded off it and uploaded on it, so neither the whole plane is held in memory nor
 * the GL thread kept from the skies for long. If it can't be loaded (a missing or malformed PNG, no memory for it, no
 * GL), the log says why and the session draws without the baked storm.
 */
// TODO: [perf] Try packing the atlas as ASTC: it would take a quarter of the memory or less, but changes how the snow's
//  fine flakes look, so judge it against the current bake on a phone before switching.
internal object StormAtlasStore {
    private val store = SharedLoad(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        release = { atlas: KailashRenderer.StormAtlas ->
            SkyContext.run { atlas.release() }
            Log.i(SKY_LOG, "Storm atlas let go")
        },
        failed = { error -> Log.e(SKY_LOG, "No storm atlas: the session's storm isn't drawn", error) },
    )

    /** The atlas, held by the caller until it lets it go (`letGo`), once for each atlas it was given; null if it can't be. */
    suspend fun atlas(context: Context): KailashRenderer.StormAtlas? = store.hold { load(context.applicationContext) }

    /** Lets go of the atlas for one holder: with none left, its textures go. */
    fun letGo() = store.letGo()

    private suspend fun load(context: Context): KailashRenderer.StormAtlas? {
        val started = System.nanoTime()
        val storm = KailashTuning.current(context.assets)?.storm ?: run {
            Log.w(SKY_LOG, "No storm atlas: kailash.json is missing or malformed")
            return null
        }
        val maxTextureSize = SkyContext.call { if (SkyContext.prepare()) SkyContext.maxTextureSize else 0 }
        if (maxTextureSize == 0) return null
        val layout = KailashRenderer.stormLayout(storm, maxTextureSize)
        if (layout.isScaled) {
            Log.i(SKY_LOG, "The storm atlas is ${layout.blue.fromWidth}×${layout.blue.fromHeight}, more than " +
                "GL_MAX_TEXTURE_SIZE $maxTextureSize: scaled to ${layout.blue.width}×${layout.blue.height}")
        }
        val blue = stream(context.assets, "kailash-storm.png", layout.blue) ?: run {
            Log.w(SKY_LOG, "No storm atlas: the session's storm isn't drawn")
            return null
        }
        val chroma = try {
            stream(context.assets, "kailash-storm-chroma.png", layout.chroma)
        } catch (error: Throwable) {
            SkyContext.run { KailashRenderer.deleteStormTexture(blue) }
            throw error
        }
        Log.i(SKY_LOG, "Storm atlas ready in ${(System.nanoTime() - started) / 1_000_000} ms")
        return KailashRenderer.StormAtlas(blue, chroma, layout.storm)
    }

    /**
     * `plane` streamed from its PNG `name` into a new texture, a band at a time; null, with the reason in the log, if
     * the PNG is missing or isn't as packed, or the GPU can't hold it. Its texture goes if it fails or is cancelled.
     */
    private suspend fun stream(assets: AssetManager, name: String, plane: KailashRenderer.StormAtlas.Plane): Int? {
        val texture = SkyContext.call(
            undo = { made -> made?.let(KailashRenderer::deleteStormTexture) },
        ) { KailashRenderer.stormTexture(plane) } ?: return null
        try {
            val band = ByteBuffer.allocateDirect(plane.bandBytes)
            withContext(Dispatchers.IO) { StormPlaneReader(assets.open(name), plane) }.use { reader ->
                for (i in 0 until plane.rows) {
                    withContext(Dispatchers.IO) { reader.readBand(band) }
                    SkyContext.call { KailashRenderer.uploadBand(texture, plane, i, band) }
                }
            }
            return texture
        } catch (error: Throwable) {
            SkyContext.run { KailashRenderer.deleteStormTexture(texture) }
            if (error !is IOException) throw error
            Log.w(SKY_LOG, "$name is missing, or isn't an 8-bit grey PNG of ${plane.fromWidth} × ${plane.fromHeight}: " +
                "${error.message}")
            return null
        }
    }

}

/**
 * Something loaded once while anyone holds it and let go when the last holder does (StormAtlasStore's bookkeeping): a
 * holder asking while it loads waits for the same load. A load that fails, by returning null or throwing anything at
 * all (said through `failed`), gives every waiting holder null and holds nothing, and the next to ask loads it again.
 * Used on one thread.
 */
internal class SharedLoad<T : Any>(
    private val scope: CoroutineScope,
    private val release: (T) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    private var held: T? = null
    private var loading: Deferred<T?>? = null

    /** How many hold it, or are waiting for it. */
    var holders = 0
        private set

    /** It, loaded with `load` if no one holds it, held until `letGo`; null if it couldn't be loaded. */
    suspend fun hold(load: suspend () -> T?): T? {
        holders += 1
        var kept = false
        try {
            held?.let {
                kept = true
                return it
            }
            // started only once it is `loading`, so a load ending at once (on an immediate dispatcher) finds itself there
            val loaded = (loading ?: scope.async(start = CoroutineStart.LAZY) { loadOnce(load) }.also { loading = it })
                .await()
            kept = loaded != null
            return loaded
        } finally {
            if (!kept) letGo()                    // failed, or the caller went while waiting
        }
    }

    /**
     * Lets go for one holder: with none left, it is released, or, still loading, its load is cancelled (Shiva's start
     * screen shown for a moment doesn't stream the whole atlas only to delete it) and the next holder loads it afresh.
     */
    fun letGo() {
        holders -= 1
        if (holders > 0) return
        loading?.let {
            loading = null
            it.cancel()
        }
        val value = held ?: return
        held = null
        release(value)
    }

    private suspend fun loadOnce(load: suspend () -> T?): T? {
        val job = currentCoroutineContext()[Job]
        val value = try {
            load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failed(error)
            null
        } finally {
            if (loading === job) loading = null                 // a cancelled load has already made way for the next
        }
        if (value != null) {
            // a load cancelled once it had finished, or every holder gone meanwhile: nobody is to hold it
            if (job?.isActive == false || holders == 0) release(value) else held = value
        }
        return value
    }
}
