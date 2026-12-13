package app.chant.aumnamahshivaya.animation

/** 0 before `a`, 1 after `b`, easing smoothly between (as Metal's `smoothstep`). */
internal fun smoothstep(a: Double, b: Double, x: Double): Double {
    val u = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
    return u * u * (3 - 2 * u)
}
