package app.chant.aumnamahshivaya.graphics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.chant.aumnamahshivaya.chant.TuningFile
import app.chant.aumnamahshivaya.chant.doubles
import org.json.JSONObject

/**
 * Aum Namah Shivaya's numbers, shared by the iOS app, the Android app, the offline preview and the tools
 * (shared/chant-assets/aum.json), so each is set in one place: the painting's canvas and places on it (image px), and
 * the choreography's timings (KindleLight). The shader's tuning is in the same file, compiled into it through KindleConstants.glsl
 * (tools/shader_constants.py).
 */
internal data class AumTuning(
    val canvas: List<Double>,
    val heart: List<Double>,
    val base: List<Double>,
    /** The painting's height, in screen heights. */
    val fill: Double,
    /** Where the drop lands on the painting (image px): the beam's foot in the shader and the start screen's reveal. */
    val dropImpact: List<Double>,
    /** The square of the start screen's rim that the splash shows (Opening; Android only: iOS has no splash picture). */
    val splashRim: Square,
    val timings: Timings,
) {
    /** A square on the painting: its centre and side, image px. */
    data class Square(val center: List<Double>, val side: Double)

    /** The choreography's timings (KindleLight), in seconds unless noted. */
    data class Timings(
        /**
         * From the moment the drop of light gathers to its landing: it hangs a moment (`hang`, 0.22 s), lets go and
         * falls ever faster, heavy, and strikes the stone exactly as "Aum" sounds.
         */
        val fallTime: Double,
        /** On the quiet screens the drop is drawn out of the letters and falls at once, quickly: no hanging, a weight's fall. */
        val restingDropTime: Double,
        /** The stone has folded back into darkness at least this long before the next "Aum". */
        val darkBefore: Double,
        /** Where the session's drop gathers (image y): just below the top of the screen (iOS: the Dynamic Island). */
        val sessionDropTop: Double,
        /** On the quiet screens a drop gathers this long before it sets off: the title's glints run in to it. */
        val restingGather: Double,
        /** How long the session's drop hangs as it gathers before it lets go. */
        val hang: Double,
        /** How the session's drop gathers speed: its place down the beam ∝ time^pull; `restingPull` the quiet screens'. */
        val pull: Double,
        val restingPull: Double,
        /** The expansion gathers pace like this power of time until "Shivaya": its acceleration growing all the while. */
        val gathering: Double,
        /**
         * After "Shivaya" it bursts on for a moment, then slows with this time constant (s): it is nearly all out about
         * 1.5 s after "Shivaya", and lives through the rest of the held vowel.
         */
        val slowing: Double,
        /** The collapse slows as (1 − its course) to this power: quick at first, slowing slowly into darkness. */
        val settling: Double,
        /** The collapse gathers its full pace in this long (s): quick, yet no jolt as it turns. */
        val turning: Double,
        /** How long the quiet screens' rim takes to come out of darkness (s): fully risen, as the first resting drop sets off. */
        val restingRise: Double,
    )

    /**
     * aum.json (staged from shared/chant-assets), read once for the whole app (iOS: AumTuning.current), by whichever
     * asks first: the service, loading the timings, or a sky. Null if missing or malformed.
     */
    companion object : TuningFile<AumTuning>("aum.json") {
        /**
         * The canvas, places and timings of aum.json, or null if it is malformed or a place isn't two numbers (as iOS's
         * AumTuning(json:)).
         */
        override fun read(file: JSONObject): AumTuning? {
            val t = file.getJSONObject("timings")
            val tuning = AumTuning(
                canvas = file.getJSONArray("canvas").doubles(),
                heart = file.getJSONArray("heart").doubles(),
                base = file.getJSONArray("base").doubles(),
                fill = file.getDouble("fill"),
                dropImpact = file.getJSONArray("dropImpact").doubles(),
                splashRim = file.getJSONObject("splashRim").let {
                    Square(center = it.getJSONArray("center").doubles(), side = it.getDouble("side"))
                },
                timings = Timings(
                    fallTime = t.getDouble("fallTime"),
                    restingDropTime = t.getDouble("restingDropTime"),
                    darkBefore = t.getDouble("darkBefore"),
                    sessionDropTop = t.getDouble("sessionDropTop"),
                    restingGather = t.getDouble("restingGather"),
                    hang = t.getDouble("hang"),
                    pull = t.getDouble("pull"),
                    restingPull = t.getDouble("restingPull"),
                    gathering = t.getDouble("gathering"),
                    slowing = t.getDouble("slowing"),
                    settling = t.getDouble("settling"),
                    turning = t.getDouble("turning"),
                    restingRise = t.getDouble("restingRise"),
                ),
            )
            return tuning.takeIf {
                listOf(it.canvas, it.heart, it.base, it.dropImpact, it.splashRim.center).all { place -> place.size == 2 }
            }
        }
    }
}

/**
 * Aum's numbers as a screen reads them (iOS: AumTuning.current, which its screens unwrap): aum.json is bundled with the
 * app and read once for it (OpeningModel reads it off the main thread as the window opens), so a screen finds it read.
 * The app can't run without it: missing or malformed, this throws, as loading the session's assets does (ChantAssets).
 */
@Composable
internal fun rememberAumTuning(): AumTuning {
    val assets = LocalContext.current.assets
    return remember { checkNotNull(AumTuning.current(assets)) { "aum.json missing, or malformed" } }
}
