package app.chant.aumnamahshivaya.graphics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.chant.aumnamahshivaya.chant.TuningFile
import app.chant.aumnamahshivaya.chant.doubles
import app.chant.aumnamahshivaya.chant.ints
import org.json.JSONObject

/**
 * The numbers Shiva Shiva's Kailash shares across the iOS app, the Android app, the offline preview and the storm
 * packer (shared/chant-assets/kailash.json), so each is set in one place.
 */
internal data class KailashTuning(
    /**
     * The canvas the layers are drawn on (px), and Kailash's summit on it: the Blender bake, the export, the shader
     * (KailashConstants.glsl) and the start screen's gusts all take them from here.
     */
    val canvas: List<Double>,
    val summit: List<Double>,
    val awareness: Awareness,
    val storm: Storm,
) {
    /** How the sky is revealed with each sung "Shiva". */
    data class Awareness(
        /** How much is revealed after each word in turn; from the last on, all of it. */
        val reach: List<Double>,
        /** How far each word's reveal holds back from its reach, scaled by [phraseBreath] for a phrase's first word. */
        val breath: Double,
        val phraseBreath: Double,
        /** Seconds after a word begins that more is revealed, and how long that takes. */
        val delay: Double,
        val ease: Double,
        /** A silence longer than this between words opens a new phrase. */
        val phraseGap: Double,
    )

    /**
     * The storm clip baked from Blender into the atlas: tools/pack_shiva_storm.py packs it to these numbers, the
     * renderer checks the atlas against them and the shader samples it by them.
     */
    data class Storm(
        val frames: Int,
        val fps: Double,
        val columns: Int,
        val rows: Int,
        /** One frame of the blue plane (width, height px), and of each of the two colour planes. */
        val tile: List<Int>,
        val chromaTile: List<Int>,
        /** Seconds into the clip when its sung phrase begins. */
        val leadIn: Double,
    ) {
        /** The clip's length in seconds. */
        val length: Double get() = frames / fps

        /** The blue plane's atlas (width, height px), and the colour planes'. */
        val atlasSize: Pair<Int, Int> get() = tile[0] * columns to tile[1] * rows
        val chromaSize: Pair<Int, Int> get() = 2 * chromaTile[0] * columns to chromaTile[1] * rows
    }

    /**
     * kailash.json (staged from shared/chant-assets), read once for the whole app (iOS: KailashTuning.current), by
     * whichever asks first; null if missing or malformed.
     */
    companion object : TuningFile<KailashTuning>("kailash.json") {
        /**
         * kailash.json's numbers, or null if it is malformed, a place or a tile isn't two numbers, or there are no
         * awareness steps (as iOS's KailashTuning(json:)).
         */
        override fun read(file: JSONObject): KailashTuning? {
            val awareness = file.getJSONObject("awareness")
            val storm = file.getJSONObject("storm")
            val tuning = KailashTuning(
                canvas = file.getJSONArray("canvas").doubles(),
                summit = file.getJSONArray("summit").doubles(),
                awareness = Awareness(
                    reach = awareness.getJSONArray("reach").doubles(),
                    breath = awareness.getDouble("breath"),
                    phraseBreath = awareness.getDouble("phraseBreath"),
                    delay = awareness.getDouble("delay"),
                    ease = awareness.getDouble("ease"),
                    phraseGap = awareness.getDouble("phraseGap"),
                ),
                storm = Storm(
                    frames = storm.getInt("frames"),
                    fps = storm.getDouble("fps"),
                    columns = storm.getInt("columns"),
                    rows = storm.getInt("rows"),
                    tile = storm.getJSONArray("tile").ints(),
                    chromaTile = storm.getJSONArray("chromaTile").ints(),
                    leadIn = storm.getDouble("leadIn"),
                ),
            )
            return tuning.takeIf {
                it.storm.tile.size == 2 && it.storm.chromaTile.size == 2 && it.awareness.reach.isNotEmpty() &&
                    it.canvas.size == 2 && it.summit.size == 2
            }
        }
    }
}

/**
 * Kailash's numbers as a screen reads them (iOS: KailashTuning.current, which its screens unwrap): kailash.json is
 * bundled with the app and read once for it (OpeningModel reads it off the main thread as the window opens), so a screen
 * finds it read. The start screen can't draw Shiva's gusts without it: missing or malformed, this throws.
 */
@Composable
internal fun rememberKailashTuning(): KailashTuning {
    val assets = LocalContext.current.assets
    return remember { checkNotNull(KailashTuning.current(assets)) { "kailash.json missing, or malformed" } }
}
