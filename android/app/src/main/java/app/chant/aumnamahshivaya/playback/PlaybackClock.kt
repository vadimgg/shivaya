package app.chant.aumnamahshivaya.playback

/**
 * A reading of the recording's clock, which the screens carry forward to each frame (iOS's TimelineView reads the
 * recording directly): its session seconds (never wrapped; the timeline wraps them only to look up a repeating cue),
 * when it was read, and whether it advances.
 */
internal data class PlaybackClock(
    val elapsed: Double,
    val sampledAtNanos: Long,
    val isAdvancing: Boolean,
) {
    /** The session's seconds at `nowNanos` (System.nanoTime), carried on from the reading while it advances. */
    fun elapsedAt(nowNanos: Long): Double =
        elapsed + if (isAdvancing) (nowNanos - sampledAtNanos).coerceAtLeast(0) / 1e9 else 0.0
}
