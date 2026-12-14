package app.chant.aumnamahshivaya.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.chant.aumnamahshivaya.chant.Chant

/**
 * The tones of the lettering, after the chant, as iOS's InkPalette: Aum Namah Shivaya's warm gold, Shiva Shiva's
 * moonlit silver-blue. `accent` for the lettering and its glow, `light` for the numbers' tops and the plainer words,
 * `glint` for light passing over them, `ring` for the light running round the button. The colours are the theme's
 * (shared/theme/tokens.json, Tokens.Color).
 */
internal data class InkPalette(val accent: Color, val light: Color, val glint: Color, val ring: Color) {
    fun accent(opacity: Double): Color = accent.copy(alpha = opacity.toFloat())

    /** `light` at `opacity`, as `accent(opacity)` is the accent. */
    fun light(opacity: Double): Color = light.copy(alpha = opacity.toFloat())

    /** Light turning to the accent, top to bottom: the large numbers. Made once per palette. */
    val lightToAccent: Brush = Brush.verticalGradient(listOf(light, accent))

    companion object {
        fun of(chant: Chant): InkPalette = when (chant) {
            Chant.AUM_NAMAH_SHIVAYA -> with(Tokens.Color.AumNamahShivaya) {
                InkPalette(Color(accent), Color(light), Color(glint), Color(ring))
            }
            Chant.SHIVA_SHIVA -> with(Tokens.Color.ShivaShiva) {
                InkPalette(Color(accent), Color(light), Color(glint), Color(ring))
            }
        }
    }
}

/** A theme colour (Tokens.Color), in sRGB as written. */
internal fun Color(rgb: TokenRGB): Color = Color(rgb.red.toFloat(), rgb.green.toFloat(), rgb.blue.toFloat())
