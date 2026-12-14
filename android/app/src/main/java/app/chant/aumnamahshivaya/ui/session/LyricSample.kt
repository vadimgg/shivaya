package app.chant.aumnamahshivaya.ui.session

/** The shared playback display inputs for a lyric. */
internal data class LyricSample(val time: Double, val dim: Double, val animated: Boolean) {
    /** How bright the lyric shows at `dim` (0 … 1), before its own fades: a fully dimmed lyric keeps a faint trace. */
    val opacity: Double get() = 1 - DIMMING * dim

    private companion object {
        /** How much of its brightness a fully dimmed lyric gives up. */
        const val DIMMING = 0.92
    }
}
