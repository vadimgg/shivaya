package app.chant.aumnamahshivaya.session

/** Carries the visuals between player readings. Some phones report FLAC position in steps of about a quarter second. */
internal class PresentationClock {
    private var current: PlaybackClock? = null

    fun elapsedAt(nowNanos: Long): Double? = current?.elapsedAt(nowNanos)

    fun read(measured: PlaybackClock): PlaybackClock {
        val elapsed = elapsedAt(measured.sampledAtNanos) ?: measured.elapsed
        val error = measured.elapsed - elapsed
        // Ignore the player's position granularity. Correct larger drift gradually, without stepping the picture.
        val drift = error - error.coerceIn(-POSITION_JITTER, POSITION_JITTER)
        val rate = 1.0 + drift.coerceIn(-MAX_RATE_CORRECTION, MAX_RATE_CORRECTION)
        return measured.copy(elapsed = elapsed, rate = rate).also { current = it }
    }

    fun reset() {
        current = null
    }

    private companion object {
        const val POSITION_JITTER = 0.27
        const val MAX_RATE_CORRECTION = 0.08
    }
}
