package app.chant.aumnamahshivaya.graphics

internal data class KailashLight(
    val aware: Double = 1.0,
    val shiva: Double = 1.0,
    val storm: ShivaStorm? = null,
    /** On the start screen: seconds since its latest gust rose (ShivaGusts), or −1. */
    val gust: Double = -1.0,
) {
    companion object {
        val startScreen = KailashLight(shiva = 0.0)
    }
}

internal data class ShivaStorm(val time: Double, val atlasTime: Double, val phraseIndex: Int, val amount: Double)
