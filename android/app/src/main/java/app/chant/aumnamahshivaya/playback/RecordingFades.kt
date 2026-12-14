package app.chant.aumnamahshivaya.playback

import app.chant.aumnamahshivaya.session.SessionPlan

/** The recording's fades (ChantRecording): in at the start, out after the last recitation or on Stop. */
internal object RecordingFades {
    /** Seconds the chant takes to rise in at the start. */
    const val FADE_IN = 2.5

    /** Seconds it takes to fade away on Stop. */
    const val STOP_FADE = 0.8

    /**
     * The chant's volume `elapsed` seconds into the session, 0…1 (before a debug jump's): rising over [FADE_IN] at
     * the start, and falling linearly after the last recitation, from the limit's fadeAt to its endTime.
     */
    fun volume(elapsed: Double, limit: SessionPlan.Limit?): Double {
        val fadeIn = elapsed / FADE_IN
        val fadeOut = limit?.let { (it.endTime - elapsed) / (it.endTime - it.fadeAt) } ?: 1.0
        return minOf(fadeIn, fadeOut).coerceIn(0.0, 1.0)
    }

    /** A Stop's fade, `fraction` of the way through [STOP_FADE]: falling linearly from the volume it stood at. */
    fun fadingAway(from: Double, fraction: Double): Double = from * (1 - fraction).coerceIn(0.0, 1.0)
}
