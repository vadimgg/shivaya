package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.chant.aumnamahshivaya.theme.TextStyle

/**
 * Lettering lit by the light passing over it, as iOS builds it: its `glow` beneath, the lettering itself (`content`),
 * and over it the LightBand of the same `text` in `style`, `pass` (0 … 1, read as it is drawn) its passage. `bandModifier`
 * is the band's, for padding it as the lettering is. Inline, so the three are composed where LitText is called.
 */
@Composable
internal inline fun LitText(
    text: String,
    style: TextStyle,
    noinline pass: () -> Double,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    bandModifier: Modifier = Modifier,
    glow: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment) {
        glow()
        content()
        LightBand(text, style, pass, bandModifier)
    }
}
