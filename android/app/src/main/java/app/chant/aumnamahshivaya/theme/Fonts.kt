package app.chant.aumnamahshivaya.theme

import androidx.annotation.FontRes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.chant.aumnamahshivaya.R

/**
 * The app's typefaces, as iOS's Fonts names them: shared/fonts, staged as font resources by the build. All under the
 * SIL Open Font License (OFL-*.txt beside them in the assets): Cormorant Garamond, Cinzel, Tiro Devanagari Sanskrit.
 */
internal object Fonts {
    /** The softer words, in Cormorant Garamond Medium Italic. */
    @FontRes
    val italic = R.font.cormorantgaramond_mediumitalic

    /** Plain reading text and the small numbers, in Cormorant Garamond Medium: its strokes hold up at small sizes. */
    @FontRes
    val body = R.font.cormorantgaramond_medium

    /** The large numbers, in Cormorant Garamond Regular. */
    @FontRes
    val text = R.font.cormorantgaramond_regular

    /** The mantra's words and the labels, in carved Roman capitals (Cinzel). */
    @FontRes
    val title = R.font.cinzel_regular

    /** The same words in Devanagari (Tiro Devanagari Sanskrit). */
    @FontRes
    val devanagari = R.font.tirodevanagarisanskrit_regular

    private val families = listOf(italic, body, text, title, devanagari).associateWith { FontFamily(Font(it)) }

    /** One of these typefaces as a Compose font family. */
    fun family(@FontRes font: Int): FontFamily = families.getValue(font)
}
