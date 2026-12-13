package app.chant.aumnamahshivaya.playback

import android.content.res.AssetManager
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.json
import app.chant.aumnamahshivaya.chant.readJson
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The voice's loudness through a chant's loop, 0 … 1 at each 60th of a second, worked out ahead from the recording
 * (tools/voice_level.py writes chant-loop-level.json) as iOS's player meter reads it while it plays: Android has no
 * meter it could read without the microphone permission. ChantRecording smooths it as iOS's `sampleLevel` does.
 */
internal class LoopLevel(
    /** The loop's length (s): a place in the file wraps at it. */
    private val duration: Double,
    private val perSecond: Int,
    private val levels: FloatArray,
) {
    /** The level at `position` seconds into the file (any number of loops on): the value of the nearest 60th. */
    fun at(position: Double): Double {
        val local = (position % duration).let { if (it < 0) it + duration else it }
        return levels[(local * perSecond).roundToInt() % levels.size].toDouble()
    }

    companion object {
        /** A chant's level file from the app's assets (staged from shared/chant-assets), or null if it has none. */
        fun load(assets: AssetManager, chant: Chant): LoopLevel? = assets.json(chant.levelFile, ::read)

        /** A level file: its `levels` (whole numbers 0 … `scale`) at `perSecond` through `duration`; null if malformed. */
        fun parse(json: String): LoopLevel? = readJson(json, ::read)

        private fun read(file: JSONObject): LoopLevel? {
            val duration = file.getDouble("duration")
            val perSecond = file.getInt("perSecond")
            val scale = file.getDouble("scale")
            val values = file.getJSONArray("levels")
            val levels = FloatArray(values.length()) { (values.getDouble(it) / scale).toFloat() }
            return LoopLevel(duration, perSecond, levels).takeIf { duration > 0 && perSecond > 0 && levels.isNotEmpty() }
        }
    }
}
