package app.chant.aumnamahshivaya.theme

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.chant.aumnamahshivaya.chant.Chant
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's lettering, as iOS's Ink: carved capitals (Cinzel), Devanagari (Tiro), and Cormorant Garamond for the numbers
 * and the softer words. Its text styles, named by role, come from the theme (Tokens.Typography): `Ink.style` makes one a
 * Compose text style, its size and tracking in sp: sp the screens' own, scaled from the iPhone's layout (DesignScale), and
 * in Settings' rows the system's font size besides (ReadingSize). Its tones come from the screen's palette (LocalInk).
 */
internal object Ink {
    /**
     * A theme text style as a Compose one: its face's font, and its size and tracking in sp. Each is made once, as iOS's
     * NumberFonts makes each number font once: InkText asks on every composition, a turning wheel's counts every frame.
     */
    fun style(style: TextStyle): ComposeTextStyle = styles.computeIfAbsent(style, ::made)

    private val styles = ConcurrentHashMap<TextStyle, ComposeTextStyle>()

    private fun made(style: TextStyle): ComposeTextStyle = ComposeTextStyle(
        fontFamily = family(style),
        fontStyle = if (style.face == TextStyle.Face.SERIF_ITALIC) FontStyle.Italic else FontStyle.Normal,
        fontWeight = if (style.face == TextStyle.Face.SERIF_LIGHT) FontWeight.Light else FontWeight.Normal,
        fontSize = style.size.sp,
        letterSpacing = style.tracking.sp,
        fontFeatureSettings = if (style.face == TextStyle.Face.NUMBER) NUMBER_FIGURES else null,
    )

    /**
     * Numbers: lining figures of even width, as iOS's Ink.text asks Core Text for (kUpperCaseNumbers,
     * kMonospacedNumbers). Cormorant Regular's default figures are old-style, whose "1" reads as an "I": "108" as "I08".
     */
    private const val NUMBER_FIGURES = "lnum, tnum"

    private fun family(style: TextStyle): FontFamily = when (style.face) {
        TextStyle.Face.CAPS -> Fonts.family(Fonts.title)
        // the large numbers in Cormorant's Regular, small ones (under 36) in Medium, whose hairlines don't vanish there
        TextStyle.Face.NUMBER -> Fonts.family(if (style.size < 36) Fonts.body else Fonts.text)
        TextStyle.Face.BODY -> Fonts.family(Fonts.body)
        TextStyle.Face.ITALIC -> Fonts.family(Fonts.italic)
        TextStyle.Face.DEVANAGARI -> Fonts.family(Fonts.devanagari)
        TextStyle.Face.SYSTEM -> FontFamily.Default
        TextStyle.Face.SERIF, TextStyle.Face.SERIF_ITALIC, TextStyle.Face.SERIF_LIGHT -> FontFamily.Serif
    }
}

/**
 * The tones a screen's lettering takes, as iOS's `@Environment(\.ink)`: each screen provides its chant's
 * (`CompositionLocalProvider(LocalInk provides InkPalette.of(chant))`). Track readers so a palette change redraws
 * the lettering without invalidating unrelated layouts and backdrops.
 */
internal val LocalInk = compositionLocalOf { InkPalette.of(Chant.AUM_NAMAH_SHIVAYA) }


/**
 * Room for a style's tracking beside its text, as SwiftUI counts the last letter's tracking in the text's width. Android
 * spaces the letters evenly about their middle, so centred text takes that room half on each side and its capitals sit
 * on the centre (BEGIN in its capsule); SwiftUI's, all after the last letter, would leave them half a space to the left.
 * Text set to one side keeps its first letter at that side.
 */
@Composable
internal fun Modifier.inkTracking(style: TextStyle, align: TextAlign = TextAlign.Center): Modifier {
    if (style.tracking <= 0) return this
    val tracking = with(LocalDensity.current) { style.tracking.sp.toDp() }
    return when (align) {
        TextAlign.Center -> padding(horizontal = tracking / 2)
        TextAlign.End, TextAlign.Right -> padding(start = tracking)
        else -> padding(end = tracking)
    }
}

/**
 * Devanagari's letters overlap where the headline joins them, so in a translucent tone each join would show as a
 * brighter seam: drawn opaque, the line is faded as a whole (`alpha`, read as it is drawn). Other faces pass as they are.
 */
internal fun Modifier.wholeFade(style: TextStyle, alpha: () -> Float): Modifier =
    if (style.face != TextStyle.Face.DEVANAGARI) this
    else drawWithContent {
        // a layer reaching a line's height past the text, for the vowel signs that rise above it and hang below
        val reach = size.height
        val fade = Paint().apply { this.alpha = alpha() }
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(-reach, -reach, size.width + reach, size.height + reach), fade)
            drawContent()
            canvas.restore()
        }
    }

/** The tone a line is drawn in within wholeFade: opaque where the line is faded as a whole. */
private fun TextStyle.drawn(color: Color): Color = if (face == TextStyle.Face.DEVANAGARI) color.copy(alpha = 1f) else color

/**
 * Text in a theme style and a tone (iOS: `Text(…).ink(style).foregroundStyle(…)`), centred as the screens set it, or
 * aligned as `align` says (Settings' rows).
 */
@Composable
internal fun InkText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center,
) {
    BasicText(
        text, modifier.inkTracking(style, align).wholeFade(style) { color.alpha },
        Ink.style(style).copy(color = style.drawn(color), textAlign = align),
    )
}

/** InkText, its tone read as it is drawn (lettering in the light passing), so a change of tone composes nothing. */
@Composable
internal fun InkText(
    text: String,
    style: TextStyle,
    color: () -> Color,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center,
) {
    BasicText(
        text, modifier.inkTracking(style, align).wholeFade(style) { color().alpha },
        Ink.style(style).copy(textAlign = align), color = { style.drawn(color()) },
    )
}

/** A length in whole minutes, as iOS's formatMinutes: "under a minute", "25 min", "1 h 40 min". */
internal fun formatMinutes(seconds: Double): String {
    val m = Math.round(seconds / 60).toInt()
    if (m < 1) return "under a minute"
    if (m < 60) return "$m min"
    val h = m / 60
    val r = m % 60
    return if (r == 0) "$h h" else "$h h $r min"
}

/** Whether a clock shows its hours: always ("0:05:23"), or only from an hour on ("28:14", "1:04:12"). */
internal enum class Hours { ALWAYS, WHEN_NEEDED }

/**
 * A length as a clock shows it: with its hours always, as iOS's `.time(pattern: .hourMinuteSecond)` ("0:05:23", the
 * meditation timer), or only when it has some ("28:14", "1:04:12").
 */
internal fun clock(seconds: Long, hours: Hours): String {
    val h = seconds / 3_600
    val m = (seconds / 60 % 60).toInt()
    val s = (seconds % 60).toInt()
    return if (h > 0 || hours == Hours.ALWAYS) "$h:${twoDigits(m)}:${twoDigits(s)}" else "$m:${twoDigits(s)}"
}

/** A number in two digits at least: "07" for 7. */
internal fun twoDigits(value: Int): String = value.toString().padStart(2, '0')

/** A length as it is spoken, as iOS's `.units(allowed: [.hours, .minutes, .seconds])`: "1 hr, 5 min, 23 sec". */
internal fun spokenDuration(seconds: Long): String {
    val parts = listOf(seconds / 3_600 to "hr", seconds / 60 % 60 to "min", seconds % 60 to "sec")
        .filter { (value, _) -> value > 0 }
        .map { (value, unit) -> "$value $unit" }
    return parts.joinToString(", ").ifEmpty { "0 sec" }
}
