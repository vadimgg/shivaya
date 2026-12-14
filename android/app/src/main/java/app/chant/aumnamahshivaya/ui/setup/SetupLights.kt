package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.theme.Color as TokenColor
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.inkTracking
import app.chant.aumnamahshivaya.theme.wholeFade
import app.chant.aumnamahshivaya.ui.components.DrawnText
import app.chant.aumnamahshivaya.ui.components.Halo
import app.chant.aumnamahshivaya.ui.components.LaidOutText
import kotlin.math.PI
import kotlin.math.sin

private typealias Style = Tokens.Typography.Setup
private typealias Emphasis = Tokens.Emphasis.Setup

// The start screen's light: the mantra's name gathering light before each drop, the thread of light the drop is drawn
// down out of the letters, and the light of its landing passing through the controls.

/**
 * The mantra's name (iOS: MantraTitle): carved capitals in its chant's light turning to its accent, the Devanagari
 * beneath, finer and quieter. Before a drop of light falls, light gathers in it: running in from both ends of the name
 * to its middle (`gather`, 0 … 1), then passing down through the Devanagari (`pour`, 0 … 1 … 0) to where the drop forms
 * beneath. Both are read as it is drawn, so the light can change on each frame without the name being composed again.
 * It takes its own chant's tones (both names are drawn while one gives way to the other). The glints' halo blurs on Android 12
 * and later; before, only the glints show.
 */
@Composable
internal fun MantraTitle(
    chant: Chant,
    modifier: Modifier = Modifier,
    gather: () -> Double = { 0.0 },
    pour: () -> Double = { 0.0 },
) {
    val tone = InkPalette.of(chant)
    val density = LocalDensity.current
    val name = Style.mantraName
    val glow = with(density) { 10.dp.toPx() }
    val title = Ink.style(name).copy(textAlign = TextAlign.Center)
    // the name as laid out, drawn again with the light of each frame, and again as the glints
    val nameText = remember { LaidOutText() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            DrawnText(chant.latin, title.copy(brush = tone.lightToAccent), Modifier.inkTracking(name), nameText) { text ->
                val shadow = Shadow(tone.accent(Tokens.Emphasis.glow + 0.25 * sin(PI * gather())), Offset.Zero, glow)
                drawText(text, brush = tone.lightToAccent, shadow = shadow)
            }
            // the glints, and their halo, over the name while they run in (nothing drawn outside it)
            fun Modifier.glints() = drawBehind {
                val g = gather()
                val text = nameText.layout ?: return@drawBehind
                if (g > 0) drawText(text, brush = glint(tone, g))
            }
            Halo(5.dp, halo = { Spacer(Modifier.matchParentSize().then(it).glints()) }) {
                Halo(2.dp, halo = { Spacer(Modifier.matchParentSize().then(it).glints()) }) {
                    Spacer(Modifier.matchParentSize().glints())
                }
            }
        }
        val devanagari = Style.mantraDevanagari
        val shine = with(density) { 9.dp.toPx() }
        DrawnText(
            chant.devanagari,
            Ink.style(devanagari).copy(
                textAlign = TextAlign.Center,
                color = tone.accent(Emphasis.mantraDevanagari),
            ),
            Modifier
                .padding(top = Tokens.Layout.Setup.mantraSpacing.dp)
                .inkTracking(devanagari)
                // drawn opaque and faded as a whole, so the headline shows no seams where its letters join
                .wholeFade(devanagari) { (Emphasis.mantraDevanagari + 0.4 * pour()).toFloat() },
        ) { text ->
            val p = pour()
            val shown = Emphasis.mantraDevanagari + 0.4 * p
            drawText(text, color = tone.accent, shadow = Shadow(tone.accent(0.6 * p / shown), Offset.Zero, shine))
        }
    }
}

/** Two glints of light, one from each end, meeting in the middle. */
private fun glint(tone: InkPalette, gather: Double): Brush {
    val c = 0.5 * gather
    val w = 0.11
    val light = tone.glint.copy(alpha = sin(PI * gather).toFloat())
    val none = Color.White.copy(alpha = 0f)
    return Brush.horizontalGradient(
        0f to none, maxOf(0.0, c - w).toFloat() to none,
        c.toFloat() to light, minOf(0.5, c + w).toFloat() to none,
        maxOf(0.5, 1 - c - w).toFloat() to none, (1 - c).toFloat() to light,
        minOf(1.0, 1 - c + w).toFloat() to none, 1f to none,
    )
}

/**
 * A fine thread of light drawn quickly down out of the letters to where the drop forms: it runs down as the light flows
 * through the Devanagari, and the drop leaves from its end at once, the thread following it away (`phase`: seconds
 * from the moment the drop forms, null while there is none; read as it is drawn). It is `length` tall, from the letters
 * down, and 12 dp wide. The halo blurs on Android 12 and later; before, only the fine thread shows.
 */
@Composable
internal fun DripThread(length: Dp, phase: () -> Double?, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Box(modifier.size(12.dp, length).clearAndSetSemantics {}) {
        fun DrawScope.thread(width: Float) {
            val p = phase() ?: return
            val grown = smoothstep(-0.13, 0.0, p)                       // run down from the letters
            val pinched = smoothstep(0.0, 0.07, p)                      // and follows the drop away
            val a = smoothstep(-0.14, -0.08, p) * (1 - smoothstep(0.04, 0.09, p))
            val from = pinched.toFloat() * size.height
            val to = grown.toFloat() * size.height
            if (to <= from + 0.5.dp.toPx() || a <= 0.01) return
            val top = ink.accent(0.25 * a)
            val bottom = TokenColor(Tokens.Color.dropThread).copy(alpha = (0.85 * a).toFloat())
            drawRoundRect(
                Brush.verticalGradient(listOf(top, bottom), startY = from, endY = to),
                Offset((size.width - width) / 2, from), Size(width, to - from), CornerRadius(width / 2),
            )
        }
        Halo(2.5.dp, halo = { Canvas(Modifier.fillMaxSize().then(it)) { thread(3.5.dp.toPx()) } }) {
            Canvas(Modifier.fillMaxSize()) { thread(1.1.dp.toPx()) }
        }
    }
}
