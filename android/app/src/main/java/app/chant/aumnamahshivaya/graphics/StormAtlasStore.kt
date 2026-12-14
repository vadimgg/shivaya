package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Shiva's storm atlas while `hold` (iOS: a view's state holding StormAtlasStore's atlas): loaded if no screen holds it
 * yet, and held for as long as the calling screen shows, or until `hold` turns false; null until it has loaded (or if
 * it can't be).
 */
@Composable
internal fun rememberStormAtlas(hold: Boolean): StormAtlas? {
    val context = LocalContext.current.applicationContext
    val atlas by produceState<StormAtlas?>(null, hold) {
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
internal object StormAtlasStore {
    private val store = SharedLoad(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        release = { atlas: StormAtlas ->
            SkyContext.run { atlas.release() }
            Log.i(SKY_LOG, "Storm atlas let go")
        },
        failed = { error -> Log.e(SKY_LOG, "No storm atlas: the session's storm isn't drawn", error) },
    )

    /** The atlas, held by the caller until it lets it go (`letGo`), once for each atlas it was given; null if it can't be. */
    suspend fun atlas(context: Context): StormAtlas? = store.hold { load(context.applicationContext) }

    /** Lets go of the atlas for one holder: with none left, its textures go. */
    fun letGo() = store.letGo()

    private suspend fun load(context: Context): StormAtlas? {
        val started = System.nanoTime()
        val storm = KailashTuning.current(context.assets)?.storm ?: run {
            Log.w(SKY_LOG, "No storm atlas: kailash.json is missing or malformed")
            return null
        }
        val maxTextureSize = SkyContext.call { if (SkyContext.prepare()) SkyContext.maxTextureSize else 0 }
        if (maxTextureSize == 0) return null
        val layout = StormAtlas.stormLayout(storm, maxTextureSize)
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
            SkyContext.run { StormAtlas.deleteStormTexture(blue) }
            throw error
        }
        Log.i(SKY_LOG, "Storm atlas ready in ${(System.nanoTime() - started) / 1_000_000} ms")
        return StormAtlas(blue, chroma, layout.storm)
    }

    /**
     * `plane` streamed from its PNG `name` into a new texture, a band at a time; null, with the reason in the log, if
     * the PNG is missing or isn't as packed, or the GPU can't hold it. Its texture goes if it fails or is cancelled.
     */
    private suspend fun stream(assets: AssetManager, name: String, plane: StormAtlas.Plane): Int? {
        val texture = SkyContext.call(
            undo = { made -> made?.let(StormAtlas.Companion::deleteStormTexture) },
        ) { StormAtlas.stormTexture(plane) } ?: return null
        try {
            val band = ByteBuffer.allocateDirect(plane.bandBytes)
            withContext(Dispatchers.IO) { StormPlaneReader(assets.open(name), plane) }.use { reader ->
                for (i in 0 until plane.rows) {
                    withContext(Dispatchers.IO) { reader.readBand(band) }
                    SkyContext.call { StormAtlas.uploadBand(texture, plane, i, band) }
                }
            }
            return texture
        } catch (error: Throwable) {
            SkyContext.run { StormAtlas.deleteStormTexture(texture) }
            if (error !is IOException) throw error
            Log.w(SKY_LOG, "$name is missing, or isn't an 8-bit grey PNG of ${plane.fromWidth} × ${plane.fromHeight}: " +
                "${error.message}")
            return null
        }
    }

}
