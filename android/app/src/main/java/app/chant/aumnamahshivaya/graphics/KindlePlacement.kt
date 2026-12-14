package app.chant.aumnamahshivaya.graphics

import androidx.compose.ui.geometry.Offset

/** Where Aum's painting lies on a screen, with the linga's foot at a given fraction of its height (no GL). */
internal object KindlePlacement {
    /** Where the painting lies: drawable px = (x, y) + image px × scale. */
    class Placement(val x: Double, val y: Double, val scale: Double)

    /** The linga's foot (`aum.base`) at `baseY` of the height, centred. */
    fun placement(aum: AumTuning, w: Double, h: Double, baseY: Double): Placement {
        val scale = h / aum.canvas[1] * aum.fill
        return Placement(w / 2 - aum.base[0] * scale, h * baseY - aum.base[1] * scale, scale)
    }

    /** The shader's drop endpoint projected into the full drawable (`w` × `h`). */
    fun dropImpact(aum: AumTuning, w: Double, h: Double, baseY: Double): Offset {
        val placed = placement(aum, w, h, baseY)
        return Offset((placed.x + aum.dropImpact[0] * placed.scale).toFloat(),
            (placed.y + aum.dropImpact[1] * placed.scale).toFloat())
    }

    /**
     * Where `square` (image px) lies on a `w` × `h` px screen, with the linga's foot at `baseY`: its centre and side,
     * px. The painting never zooms and the stone never moves, so this is where the start screen draws it.
     */
    fun onScreen(aum: AumTuning, square: AumTuning.Square, w: Double, h: Double, baseY: Double): Pair<Offset, Double> {
        val placed = placement(aum, w, h, baseY)
        val center = Offset((placed.x + square.center[0] * placed.scale).toFloat(),
            (placed.y + square.center[1] * placed.scale).toFloat())
        return center to square.side * placed.scale
    }

    /** The image y on screen at `y` (a fraction of the screen's height), with the linga's foot at `baseY`. */
    fun imageY(aum: AumTuning, atScreenFraction: Double, baseY: Double): Double =
        aum.base[1] + (atScreenFraction - baseY) * aum.canvas[1] / aum.fill
}
