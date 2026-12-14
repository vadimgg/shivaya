package app.chant.aumnamahshivaya.ui.setup

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SweepGradientShader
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
import app.chant.aumnamahshivaya.theme.TextStyle
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.inkTracking
import app.chant.aumnamahshivaya.theme.wholeFade
import app.chant.aumnamahshivaya.ui.components.LaidOutText
import kotlin.math.PI
import kotlin.math.sin

private typealias Style = Tokens.Typography.Setup
private typealias Emphasis = Tokens.Emphasis.Setup

// The start screen's light: the mantra's name gathering light before each drop, the thread of light the drop is drawn
// down out of the letters, and the light of its landing passing through the controls.

/**
 * Whether the halos are drawn: Modifier.blur needs Android 12 (RenderEffect), and is ignored before it, where a halo
 * would show as a sharp copy of its light.
 */
private val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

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
    // the name and the Devanagari as laid out, drawn again with the light of each frame
    val nameText = remember { LaidOutText() }
    val devanagariText = remember { LaidOutText() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            BasicText(
                chant.latin,
                Modifier.inkTracking(name).drawWithContent {
                    val text = nameText.layout ?: return@drawWithContent
                    val shadow = Shadow(tone.accent(Tokens.Emphasis.glow + 0.25 * sin(PI * gather())), Offset.Zero, glow)
                    drawText(text, brush = tone.lightToAccent, shadow = shadow)
                },
                style = title.copy(brush = tone.lightToAccent),
                onTextLayout = { nameText.layout = it },
            )
            // the glints, and their halo, over the name while they run in (nothing drawn outside it)
            fun Modifier.glints() = drawBehind {
                val g = gather()
                val text = nameText.layout ?: return@drawBehind
                if (g > 0) drawText(text, brush = glint(tone, g))
            }
            if (blurs) {
                Spacer(Modifier.matchParentSize().blur(5.dp, BlurredEdgeTreatment.Unbounded).glints())
                Spacer(Modifier.matchParentSize().blur(2.dp, BlurredEdgeTreatment.Unbounded).glints())
            }
            Spacer(Modifier.matchParentSize().glints())
        }
        val devanagari = Style.mantraDevanagari
        val shine = with(density) { 9.dp.toPx() }
        BasicText(
            chant.devanagari,
            Modifier
                .padding(top = Tokens.Layout.Setup.mantraSpacing.dp)
                .inkTracking(devanagari)
                // drawn opaque and faded as a whole, so the headline shows no seams where its letters join
                .wholeFade(devanagari) { (Emphasis.mantraDevanagari + 0.4 * pour()).toFloat() }
                .drawWithContent {
                    val text = devanagariText.layout ?: return@drawWithContent
                    val p = pour()
                    val shown = Emphasis.mantraDevanagari + 0.4 * p
                    drawText(text, color = tone.accent, shadow = Shadow(tone.accent(0.6 * p / shown), Offset.Zero, shine))
                },
            Ink.style(devanagari).copy(
                textAlign = TextAlign.Center,
                color = tone.accent(Emphasis.mantraDevanagari),
            ),
            onTextLayout = { devanagariText.layout = it },
        )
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

/** A landing's light at something: how warm it is (`glow`) and the light passing through it (`pass`, 0 … 1). */
internal data class Lit(val glow: Double = 0.0, val pass: Double = -1.0)

/**
 * The light as lettering shows it: its glow, and its band only while it passes (0 … 1; LightBand draws nothing
 * outside), so light that has gone by compares equal to none and what it lights isn't composed again for it.
 */
internal val Lit.onLettering: Lit get() = if (pass > 0 && pass < 1) this else copy(pass = -1.0)

/**
 * A band of light passing down through some lettering as the light reaches it (`at` 0 … 1 its passage, nothing
 * outside), with a soft halo: `text` in `style`, drawn over the lettering it lights. Its layout is ready before the
 * band arrives, and `at` is read as it is drawn. The halo blurs on Android 12 and later.
 */
@Composable
internal fun LightBand(
    text: String,
    style: TextStyle,
    at: () -> Double,
    modifier: Modifier = Modifier,
    sweep: LightBand.Sweep = LightBand.Sweep.DOWN,
) {
    val glint = LocalInk.current.glint
    val laidOut = remember { LaidOutText() }
    // the lettering laid out, and drawn only as the band: its passage, read as it is drawn
    fun Modifier.band() = drawWithContent {
        val layout = laidOut.layout ?: return@drawWithContent
        val passage = at()
        if (passage > 0 && passage < 1) drawText(layout, gradient(passage, sweep, glint), alpha = 1f)
    }
    Box(modifier.clearAndSetSemantics {}.graphicsLayer {
        val passage = at()
        alpha = if (passage > 0 && passage < 1) 1f else 0f
    }) {
        // the halo beneath the band, as the lettering's size
        if (blurs) Spacer(Modifier.matchParentSize().blur(4.dp, BlurredEdgeTreatment.Unbounded).band())
        BasicText(
            text, Modifier.inkTracking(style).band(), Ink.style(style).copy(textAlign = TextAlign.Center),
            onTextLayout = { laidOut.layout = it },
        )
    }
}

internal object LightBand {
    /** Which way the band passes: down through the lettering, or across it from left to right. */
    enum class Sweep { DOWN, ACROSS }
}

private fun gradient(at: Double, sweep: LightBand.Sweep, glint: Color): Brush {
    val c = -0.25 + 1.5 * at
    val w = 0.32
    val light = glint.copy(alpha = (0.55 * sin(PI * at)).toFloat())
    val none = light.copy(alpha = 0f)
    fun clip(x: Double) = x.coerceIn(0.0, 1.0).toFloat()
    val stops = arrayOf(
        0f to none, clip(c - w) to none, clip(c) to light, clip(c + w) to none, 1f to none,
    )
    return when (sweep) {
        LightBand.Sweep.DOWN -> Brush.verticalGradient(*stops)
        LightBand.Sweep.ACROSS -> Brush.horizontalGradient(*stops)
    }
}

/**
 * Two lights running round a capsule's outline from its top, one each way, meeting at its bottom (`at` 0 … 1 where they
 * are, `alpha` how bright, both read as they are drawn), over the capsule the modifier gives it. The halo blurs on
 * Android 12 and later; before, only the fine line shows.
 */
@Composable
internal fun RingRun(at: () -> Double, alpha: () -> Double, modifier: Modifier = Modifier) {
    val running by remember(alpha) { derivedStateOf { alpha() > 0.01 } }
    if (!running) return
    val ring = LocalInk.current.ring
    fun DrawScope.run(width: Float) {
        val a = alpha()
        if (a > 0.01) strokeBorder(ringStops(at(), a, ring), width)
    }
    Box(modifier) {
        if (blurs) {
            Canvas(Modifier.fillMaxSize().blur(3.dp, BlurredEdgeTreatment.Unbounded)) { run(2.dp.toPx()) }
        }
        Canvas(Modifier.fillMaxSize()) { run(0.8.dp.toPx()) }
    }
}

/** From the top (0) round to the bottom (0.5): a bright head, a short tail of light behind it, each way. */
private fun ringStops(at: Double, alpha: Double, ring: Color): List<Pair<Float, Color>> {
    val r = 0.5 * at
    val tail = 0.18
    val lead = 0.03
    val light = ring.copy(alpha = (0.65 * alpha).toFloat())
    val none = light.copy(alpha = 0f)
    fun clip(x: Double, lo: Double, hi: Double) = x.coerceIn(lo, hi).toFloat()
    return listOf(
        0f to none, clip(r - tail, 0.0, 0.5) to none,
        clip(r, 0.0, 0.5) to light, clip(r + lead, 0.0, 0.5) to none,
        clip(1 - r - lead, 0.5, 1.0) to none, clip(1 - r, 0.5, 1.0) to light,
        clip(1 - r + tail, 0.5, 1.0) to none, 1f to none,
    )
}

/** A capsule's outline `width` px wide inside its bounds, in an angular gradient from the top round clockwise. */
private fun DrawScope.strokeBorder(stops: List<Pair<Float, Color>>, width: Float) {
    val inset = width / 2
    val box = Size(size.width - width, size.height - width)
    drawRoundRect(
        AngularBrush(stops), Offset(inset, inset), box, CornerRadius(box.minDimension / 2), style = Stroke(width),
    )
}

/** An angular gradient round the middle, starting at the top and running clockwise (iOS: from −90°). */
private class AngularBrush(private val stops: List<Pair<Float, Color>>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val middle = Offset(size.width / 2, size.height / 2)
        return SweepGradientShader(middle, stops.map { it.second }, stops.map { it.first }).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setRotate(-90f, middle.x, middle.y) })
        }
    }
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
        if (blurs) Canvas(Modifier.fillMaxSize().blur(2.5.dp, BlurredEdgeTreatment.Unbounded)) { thread(3.5.dp.toPx()) }
        Canvas(Modifier.fillMaxSize()) { thread(1.1.dp.toPx()) }
    }
}
