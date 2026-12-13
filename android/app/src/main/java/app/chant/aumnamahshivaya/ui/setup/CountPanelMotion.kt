package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.core.FiniteAnimationSpec
import app.chant.aumnamahshivaya.animation.delayed
import app.chant.aumnamahshivaya.animation.easeIn
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.easeOut
import app.chant.aumnamahshivaya.animation.spring
import app.chant.aumnamahshivaya.theme.Tokens

private typealias Time = Tokens.Motion.CountPanel

/**
 * How the count panel comes and goes (iOS: CountPanelMotion). Opening, the other counts unfold from the chosen one (the
 * nearest first) and the buttons come out to either side; closing runs back, quicker, the farthest counts first. With
 * "Remove animations", the system ends Compose's animations at once. (The start screen's lines, the veil and the
 * panel's name move as they do for Settings: SettingsMotion.)
 */
internal object CountPanelMotion {
    /** After closing, until the panel has gone and the wheel shows its count again. */
    const val closed = Time.closed

    /** A count gliding into the middle, or the list closing up after one is taken off. */
    fun <T> glide(): FiniteAnimationSpec<T> = spring(Time.glide, Time.glideBounce)

    /** The chosen count turning into dials, or back. */
    fun <T> dials(): FiniteAnimationSpec<T> = easeInOut(Time.dials)

    /** The count `order` places from the chosen one. */
    fun row(order: Int, unfolding: Boolean): FiniteAnimationSpec<Float> =
        if (unfolding) delayed(spring(Time.unfold, Time.unfoldBounce), Time.unfoldDelay + Time.unfoldStagger * order)
        else easeIn(Time.fold, Time.foldStagger * maxOf(8 - order, 0))

    fun buttons(showing: Boolean): FiniteAnimationSpec<Float> =
        if (showing) easeOut(Time.buttonsShowing, Time.buttonsShowingDelay) else easeIn(Time.buttonsHiding)
}
