package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.Tokens

/**
 * The looks of a circle of light ("pause", "play"), as iOS's CircleOfLight: the session's pause and play (iOS keeps it
 * in `Shared/` for the Live Activity too; Android's lock screen is the system's media notification).
 */
internal object CircleOfLight {
    /**
     * A place's look, as iOS's: the session's circles take a soft gradient and a glow (iOS's Live Activity, the other
     * place, has no counterpart on Android).
     */
    data class Look(
        /** The symbol's size against the circle's, and its opacity. */
        val symbolScale: Double,
        val symbol: Double,
        /** The fill's opacity at the top and bottom, the outline's, and the glow's. */
        val fillTop: Double,
        val fillBottom: Double,
        val stroke: Double,
        val glow: Double,
    ) {
        companion object {
            val session = Look(
                symbolScale = 0.26, symbol = Tokens.Emphasis.Accent.strong,
                fillTop = Tokens.Emphasis.Session.roundFillTop, fillBottom = Tokens.Emphasis.Session.roundFillBottom,
                stroke = Tokens.Emphasis.Session.roundStroke, glow = Tokens.Emphasis.Session.roundGlow,
            )
        }
    }
}

/**
 * A circle of light with a symbol in it, `size` across, in `accent` as `look` says (iOS: CircleOfLight). The glow only
 * where the look has one: the circle blurred beneath it, at the glow's strength (Android 12 and later; before, a radial
 * gradient as far).
 */
@Composable
internal fun CircleOfLight(
    symbol: ChantIcon.Symbol,
    size: Dp,
    accent: Color,
    look: CircleOfLight.Look,
    modifier: Modifier = Modifier,
) {
    val glows = look.glow > 0
    Box(modifier) {
        if (glows && Glow.drawn == Glow.BLURRED) Circle(symbol, size, accent, look, look.glow, Modifier.shadowBlur(GLOW_RADIUS))
        Circle(
            symbol, size, accent, look, 1.0,
            if (glows) Modifier.roundGlowFallback(accent.copy(alpha = accent.alpha * look.glow.toFloat()), GLOW_RADIUS) else Modifier,
        )
    }
}

/** How far the session's circles glow: iOS's shadow radius (pt). */
private const val GLOW_RADIUS = 16.0

/** The circle: a gradient in the accent within a fine outline, the symbol in the middle; each opacity times `strength`. */
@Composable
private fun Circle(
    symbol: ChantIcon.Symbol,
    size: Dp,
    accent: Color,
    look: CircleOfLight.Look,
    strength: Double,
    modifier: Modifier = Modifier,
) {
    fun tone(opacity: Double) = accent.copy(alpha = accent.alpha * (opacity * strength).toFloat())
    Box(
        modifier
            .size(size)
            .drawBehind {
                drawCircle(Brush.verticalGradient(listOf(tone(look.fillTop), tone(look.fillBottom))))
                drawCircle(tone(look.stroke), style = Stroke(0.7.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        ChantIcon(
            symbol, size * (look.symbolScale * 1.25).toFloat(), tone(look.symbol),
            Modifier.offset(x = if (symbol == ChantIcon.Symbol.PLAY) size * 0.03f else 0.dp),  // the triangle's weight, centred
        )
    }
}
