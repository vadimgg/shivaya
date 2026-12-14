package app.chant.aumnamahshivaya

import android.content.res.AssetManager
import android.util.Log
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashChoreography
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.playback.LoopLevel
import app.chant.aumnamahshivaya.playback.PLAYBACK_LOG

/**
 * What the chant's session needs from the assets: the timelines, Aum's numbers, the voice's loudness through the loops
 * and Shiva's choreography (ChantPlaybackService loads them on its worker and hands them over on the main thread).
 */
internal data class ChantAssets(
    val timelines: Map<Chant, ChantTimeline>,
    val aum: AumTuning,
    val levels: Map<Chant, LoopLevel>,
    val kailash: KailashChoreography?,
) {
    companion object {
        /** Reads them all, on the calling (worker) thread. */
        fun load(assets: AssetManager): ChantAssets {
            val timelines = buildMap {
                for (chant in Chant.entries) {
                    val timeline = ChantTimeline.load(assets, chant)
                    if (timeline != null) put(chant, timeline) else Log.w(PLAYBACK_LOG, "Invalid timings for ${chant.title}")
                }
            }
            // Aum's numbers: a bundled file, which must be there (as iOS's AumTuning.current)
            val aum = AumTuning.current(assets) ?: error("aum.json missing, or malformed")
            // the voice's loudness through each loop that has it, for the sky (iOS reads the player's meter)
            val levels = Chant.entries.mapNotNull { chant -> LoopLevel.load(assets, chant)?.let { chant to it } }.toMap()
            // Shiva's choreography, once, as iOS's ChantApp builds it
            val kailash = timelines[Chant.SHIVA_SHIVA]?.let { shiva ->
                val tuning = KailashTuning.current(assets)
                if (tuning == null) Log.w(PLAYBACK_LOG, "Invalid kailash.json")
                tuning?.let { KailashChoreography(shiva, it) }
            }
            return ChantAssets(timelines, aum, levels, kailash)
        }
    }
}
