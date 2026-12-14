package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.ui.components.Glow
import app.chant.aumnamahshivaya.ui.components.roundGlowFallback
import app.chant.aumnamahshivaya.ui.components.shadowBlur

/**
 * A switch drawn in the chant's ink: a hairline track, its knob dim at rest and lit when on, in place of the system's
 * bright white knob, which outshone everything else on the dark. Its size is iOS's (in code there too).
 */
@Composable
internal fun InkSwitch(on: Boolean, enabled: Boolean = true) {
    val ink = LocalInk.current
    val lit by animateFloatAsState(if (on) 1f else 0f, SettingsMotion.toggle, label = "switch")
    val width = 48.dp
    val height = 28.dp
    val knob = 20.dp
    val inset = 4.dp
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer { alpha = if (enabled) 1f else Emphasis.switchDisabled.toFloat() }
            .drawBehind {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(ink.accent(Emphasis.switchOnFill * lit), cornerRadius = radius)
                val stroke = 0.8.dp.toPx()
                drawRoundRect(
                    lerp(ink.accent(Emphasis.switchOffStroke), ink.accent(Emphasis.switchOnStroke), lit),
                    Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke),
                    CornerRadius((size.height - stroke) / 2), style = Stroke(stroke),
                )
            },
    ) {
        val place = Modifier.offset { IntOffset((inset + (width - knob - inset * 2) * lit).roundToPx(), inset.roundToPx()) }
        // the knob's glow when on (iOS: a shadow of 6 pt in the accent): the knob blurred beneath it (Android 12 and
        // later), or before, a radial gradient as far
        val glow = ink.accent(Emphasis.switchKnobGlow * lit)
        if (Glow.drawn == Glow.BLURRED) Box(place.size(knob).shadowBlur(6.0).background(glow, CircleShape))
        Box(
            place
                .size(knob)
                .roundGlowFallback(glow, 6.0)
                .background(ink.accent(Emphasis.switchOffKnob), CircleShape)
                .graphicsLayer { alpha = lit }
                .background(ink.lightToAccent, CircleShape),
        )
    }
}
