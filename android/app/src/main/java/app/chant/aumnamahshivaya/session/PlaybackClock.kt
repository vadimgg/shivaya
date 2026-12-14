package app.chant.aumnamahshivaya.session

/**
 * A reading of the recording's clock, which the screens carry forward to each frame (iOS's TimelineView reads the
 * recording directly): its session seconds (never wrapped; the timeline wraps them only to look up a repeating cue),
 * when it was read, and whether it advances.
 */
internal data class PlaybackClock(
    val elapsed: Double,
    val sampledAtNanos: Long,
    val isAdvancing: Boolean,
    val rate: Double = 1.0,
) {
    /** The session's seconds at `nowNanos` (System.nanoTime), carried on from the reading while it advances. */
    fun elapsedAt(nowNanos: Long): Double =
        elapsed + if (isAdvancing) (nowNanos - sampledAtNanos).coerceAtLeast(0) / 1e9 * rate else 0.0
}
