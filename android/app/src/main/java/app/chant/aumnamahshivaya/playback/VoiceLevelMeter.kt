package app.chant.aumnamahshivaya.playback

import kotlin.math.pow

/**
 * The voice's smoothed loudness, 0…1: rising quickly, falling slowly, by the time since it was last sampled (the steps
 * are a 60th of a second's), so the response is the same at any frame rate. As iOS's sampleLevel, which reads the
 * player's meter; here the loudness is worked out ahead (LoopLevel). One for each recording, used on the main thread.
 */
internal class VoiceLevelMeter {
    private var level = 0.0
    /** When the level was last asked (System.nanoTime, in seconds); null before the first time. */
    private var sampledAt: Double? = null

    /** The level at `nowNanos` (System.nanoTime), moved toward `target` (null: not playing) by the time since the last. */
    fun sample(nowNanos: Long, target: Double?): Double {
        val now = nowNanos / 1e9
        val steps = sampledAt?.let { (now - it).coerceIn(0.0, 0.1) * 60 } ?: 1.0
        sampledAt = now
        level = smoothed(level, target, steps)
        return level
    }

    companion object {
        /**
         * The level `steps` 60ths of a second on from `level`, toward `target` (rising by a quarter of the way a step,
         * falling by 0.06), or with no target (not playing) dying away by 0.9 a step, as iOS's sampleLevel.
         */
        internal fun smoothed(level: Double, target: Double?, steps: Double): Double {
            if (target == null) return level * 0.9.pow(steps)
            val rate = if (target > level) 0.25 else 0.06
            return level + (target - level) * (1 - (1 - rate).pow(steps))
        }
    }
}
