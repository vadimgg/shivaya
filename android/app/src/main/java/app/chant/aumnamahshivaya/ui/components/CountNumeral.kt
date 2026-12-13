package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.setup.LightBand
import app.chant.aumnamahshivaya.ui.setup.Lit
// TODO: [arch] A shared component depending on a screen package: ui.components → ui.setup here and in NumberDial.kt,
//  while ui.setup depends on ui.components (a cycle). Lit and LightBand are drawn by this component, PlanControls,
//  SetupLights' MantraTitle and the count panel: move them out of ui/setup/SetupLights.kt into ui/components (one
//  LightBand.kt holding Lit and LightBand), and do the same on iOS (Lit and LightBand out of
//  UI/Setup/SetupLights.swift into UI/Components/LightBand.swift), which has the same Components → Setup dependency,
//  so the two trees still match.

/**
 * A count as the start screen shows its chosen one: Cormorant's figures, light turning to the accent, in the accent's
 * glow; brightening as light passes over it (`lit`), its glow and light fading away from the middle (`near`, 1 … 0).
 * The wheel, the count panel and the panel's dials all draw their counts with it, so the hand-over between them can't
 * be seen.
 */
@Composable
internal fun CountNumeral(text: String, modifier: Modifier = Modifier, lit: Lit = Lit(), near: Double = 1.0) {
    CountNumeral(text, modifier, { lit }) { near }
}

/**
 * A count as CountNumeral draws it, its light (`lit`) and `near` read as it is drawn (light passing over the wheel's
 * count, a dial's counts turning under the finger), so its frames compose nothing but light coming and going.
 */
@Composable
internal fun CountNumeral(text: String, modifier: Modifier = Modifier, lit: () -> Lit = { Lit() }, near: () -> Double) {
    val ink = LocalInk.current
    val style = Ink.style(Tokens.Typography.countNumeral).copy(textAlign = TextAlign.Center)
    val glowing by remember(lit) { derivedStateOf { lit().glow > 0 } }
    Box(modifier) {
        // A reel shows several numerals at once. A text shadow keeps each glyph to one draw.
        GlowingText(
            text, style.copy(brush = ink.lightToAccent),
            glow = { ink.accent(Tokens.Emphasis.glow + 0.3 * lit().glow) }, radius = { 18 + 10 * lit().glow },
            strength = { near().toFloat() },
            drawing = Glow.STAND_IN,
        )
        // brightening toward white
        if (glowing) {
            BasicText(
                text, Modifier.graphicsLayer { alpha = near().toFloat() }, style,
                color = { ink.glint.copy(alpha = (0.25 * lit().glow).toFloat()) },
            )
        }
        // its band only while light passes, and only near the middle
        LightBand(text, Tokens.Typography.countNumeral, { lit().pass.takeIf { it >= 0 && near() > 0.5 } ?: -1.0 })
    }
}

/**
 * `text` in `style`, in a glow of `glow` spreading as far as an iOS shadow of `radius` points: the text blurred beneath
 * itself (Android 12 and later; before, a text shadow, which Android cuts off at its radius).
 */
@Composable
internal fun GlowingText(
    text: String,
    style: ComposeTextStyle,
    glow: Color,
    radius: Double,
    modifier: Modifier = Modifier,
) = GlowingText(text, style, { glow }, { radius }, modifier)

/** GlowingText, its glow, radius and `strength` read as it is drawn (light passing, a dial turning). */
@Composable
internal fun GlowingText(
    text: String,
    style: ComposeTextStyle,
    glow: () -> Color,
    radius: () -> Double,
    modifier: Modifier = Modifier,
    strength: () -> Float = { 1f },
    drawing: Glow = Glow.drawn,
) {
    Box(modifier) {
        when (drawing) {
            Glow.BLURRED -> {
                // the glow is the text's copy: TalkBack reads the text once
                BasicText(
                    text,
                    Modifier
                        .clearAndSetSemantics {}
                        .graphicsLayer { alpha = strength() }
                        .shadowBlur(radius),
                    // a colour of its own in place of the text's brush, which would win over `color` (the glow
                    // then drawn in the text's full light, three times as strong)
                    style.copy(color = Color.Black), color = { glow() },
                )
                BasicText(text, style = style)
            }
            // the text drawn again with its shadow, as BasicText would draw it with the shadow in its style
            Glow.STAND_IN -> {
                val laidOut = remember { LaidOutText() }
                BasicText(
                    text,
                    Modifier.drawWithContent {
                        val layout = laidOut.layout ?: return@drawWithContent
                        val color = glow()
                        val shadow = Shadow(
                            color.copy(alpha = color.alpha * strength()), Offset.Zero, (radius() / SHADOW_SIGMA).dp.toPx(),
                        )
                        drawText(layout, shadow = shadow)
                    },
                    style, onTextLayout = { laidOut.layout = it },
                )
            }
        }
    }
}
