package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.delayed
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.smooth
import app.chant.aumnamahshivaya.theme.Tokens

private typealias Time = Tokens.Motion.Settings

/**
 * How the start screen and its settings give way to each other (iOS: SettingsMotion). Everything flows one way:
 * opening, the start screen's lines lift and dissolve, the nearest the Settings button first (as the chant's name does
 * when the chant changes: drifting apart and fading), the settings' name gathers in the title's place and its
 * rows rise into place after it, one by one; closing runs back down, a little quicker. With "Remove animations", the
 * system ends Compose's animations at once. Its springs and curves are SwiftUI's (Springs.kt).
 */
internal object SettingsMotion {
    /** Which way a line, the veil or the footer's word is moving: into view, or out of it. */
    enum class Way { COMING, GOING }

    const val veil = Tokens.Color.Veil.settings

    /** After closing, how long before the settings layer has gone and can be let go. */
    const val closed = Time.closed

    /**
     * A line of the start screen: `order` steps along the way the motion travels. Coming back, it waits for the
     * settings' name to clear the title's place, so the two names never stand over each other.
     */
    fun startLine(order: Int, way: Way): AnimationSpec<Float> = when (way) {
        Way.GOING -> easeInOut(Time.startLineGoing, Time.startLineGoingStagger * order)
        Way.COMING -> delayed(smooth(Time.startLineComing), Time.startLineComingDelay + Time.startLineComingStagger * order)
    }

    /**
     * A line of the settings, `order` from the top: its name (0) gathers once the chant's name has nearly gone, its
     * rows rise from just before that, one after another; going, all sink from the top down, the name first.
     */
    fun settingsLine(order: Int, way: Way): AnimationSpec<Float> = when (way) {
        Way.COMING -> delayed(
            smooth(Time.lineComing),
            if (order == 0) Time.nameComingDelay else Time.rowsComingDelay + Time.rowsComingStagger * (order - 1),
        )
        Way.GOING -> easeInOut(Time.lineGoing, Time.lineGoingStagger * order)
    }

    fun veil(way: Way): AnimationSpec<Float> = easeInOut(Time.veil, if (way == Way.COMING) 0.0 else Time.veilGoingDelay)

    /** The footer's Settings ⇄ Back: the word going quickly, the word coming a moment later, so they don't cross. */
    fun link(way: Way): AnimationSpec<Float> = when (way) {
        Way.COMING -> delayed(smooth(Time.linkComing), Time.linkComingDelay)
        Way.GOING -> easeInOut(Time.linkGoing)
    }

    /** The ink switch's knob moving across. */
    val toggle: AnimationSpec<Float> get() = easeInOut(Time.toggle)

    /** A row coming or going with a switch or a tap (the reminder's time, its editor), as quickly as the knob moves. */
    fun <T> revealed(): FiniteAnimationSpec<T> = easeInOut(Time.toggle)
}

/**
 * Dissolves the content (iOS: Dissolve): at `amount` 1 it has drifted `rise` dp up (down if negative), spread a little,
 * blurred and faded away; at 0 it is in place. The blur draws on Android 12 and later; before, it only drifts and fades.
 * `amount` is read as the layer is drawn, so its animation composes nothing.
 */
internal fun Modifier.dissolve(amount: () -> Float, rise: Float = 12f, spread: Float = 0.05f, blur: Float = 4f): Modifier =
    graphicsLayer {
        val amount = amount()
        scaleX = 1 + spread * amount
        translationY = -rise.dp.toPx() * amount
        alpha = 1 - amount
        val radius = blur.dp.toPx() * amount
        renderEffect = if (radius > 0 && amount < 1) BlurEffect(radius, radius, TileMode.Decal) else null
        // Wide rows can fade their text and controls directly. Only the small titles blur.
        compositingStrategy = if (radius > 0 && amount < 1) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
        transformOrigin = TransformOrigin.Center
    }

/** How many lines of the start screen give way to the settings (`settingsAway`). */
private const val START_LINES = 3

/**
 * A line of the start screen giving way to the settings, or coming back (iOS: SettingsAway): `fromButton` 0 for the
 * line nearest the Settings button (Begin), then upward to the title (2). They leave from the button up and return from
 * the top down.
 */
internal fun Modifier.settingsAway(way: SettingsMotion.Way, fromButton: Int): Modifier = composed {
    val order = if (way == SettingsMotion.Way.GOING) fromButton else START_LINES - 1 - fromButton
    val amount = animateFloatAsState(
        if (way == SettingsMotion.Way.GOING) 1f else 0f, SettingsMotion.startLine(order, way), label = "settingsAway",
    )
    dissolve({ amount.value }, rise = 14f, blur = if (fromButton == 2) 4f else 0f)
}

/** A line of the settings rising into place from below, or sinking away (iOS: SettingsLine): `order` from the top. */
internal fun Modifier.settingsLine(way: SettingsMotion.Way, order: Int, spread: Float = 0f): Modifier = composed {
    val amount = animateFloatAsState(
        if (way == SettingsMotion.Way.COMING) 0f else 1f, SettingsMotion.settingsLine(order, way), label = "settingsLine",
    )
    dissolve({ amount.value }, rise = -16f, spread = spread, blur = if (order == 0) 3f else 0f)
}
