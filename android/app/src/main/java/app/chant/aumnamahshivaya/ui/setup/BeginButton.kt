package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.CapsuleButtonStyle
import app.chant.aumnamahshivaya.ui.components.Glow
import app.chant.aumnamahshivaya.ui.components.LightBand
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.components.capsuleButton
import app.chant.aumnamahshivaya.ui.components.capsuleFace
import app.chant.aumnamahshivaya.ui.components.capsuleGlowFallback
import app.chant.aumnamahshivaya.ui.components.shadowBlur
import kotlin.math.pow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SweepGradientShader

/**
 * Begin, and its light when a landing's light reaches it: two lights set off round its outline from the top at the
 * pace the light arrived (~320 dp/s), slowing smoothly to rest as they meet at the bottom (1.5 s); as they settle it
 * fills with a faint warm glow and a shine passes across the word; then it settles. Its glow is the button blurred
 * beneath it, as iOS's shadow (Android 12 and later; before, a haze round it: Glow). Its light is read as it is
 * drawn, so light passing composes it only as it comes and goes. Disabled (while the chant changes or loads), its word
 * fades to faint, as iOS's disabled button dims.
 */
@Composable
internal fun BeginButton(lit: () -> Lit, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    val run = { BeginRun(lit().run) }
    fun look(run: BeginRun, strength: Double): CapsuleButtonStyle {
        val tint = if (enabled) Tokens.Emphasis.Accent.strong + 0.1 * run.warm else Tokens.Emphasis.faint
        return CapsuleButtonStyle(
            Tokens.Layout.Setup.beginVertical, Tokens.Layout.Setup.beginHorizontal,
            tint = ink.accent(tint * strength), outline = ink.accent((Tokens.Emphasis.outline + 0.2 * run.warm) * strength),
            lineWidth = 0.6 + 0.15 * run.warm, fill = ink.accent(0.09 * run.filled * strength),
        )
    }
    /** Its glow's look: the button at the glow's strength. */
    fun glow(run: BeginRun) = look(run, Tokens.Emphasis.Setup.beginGlow + 0.18 * run.warm + 0.15 * run.filled)
    /** How far its glow spreads (iOS's shadow radius). */
    fun glowRadius(run: BeginRun) = 14 + 6 * run.warm
    // its padding and size, which the light doesn't change
    val shape = look(BeginRun(0.0), 1.0)
    Box(modifier, contentAlignment = Alignment.Center) {
        when (Glow.drawn) {
            Glow.BLURRED -> Box(
                Modifier.matchParentSize().clearAndSetSemantics {}.shadowBlur { glowRadius(run()) }
                    .capsuleFace(shape) { glow(run()) },
                contentAlignment = Alignment.Center,
            ) {
                InkText(BEGIN, Tokens.Typography.button, { glow(run()).tint })
            }
            Glow.STAND_IN -> Box(
                Modifier.matchParentSize().capsuleGlowFallback({ glow(run()).outline }, { glowRadius(run()) }),
            )
        }
        Box(Modifier.capsuleButton(shape, enabled, onClick) { look(run(), 1.0) }, contentAlignment = Alignment.Center) {
            InkText(BEGIN, Tokens.Typography.button, { look(run(), 1.0).tint })
            LightBand(BEGIN, Tokens.Typography.button, { run().shine }, sweep = LightBand.Sweep.ACROSS)
        }
        RingRun({ run().ring }, { run().shown }, Modifier.matchParentSize())
    }
}

/** Begin's run at `u`, the time through it (0 … 1, and on as it settles). */
private class BeginRun(u: Double) {
    /** Where the lights are: quick, easing to rest. */
    val ring = 1 - (1 - u.coerceIn(0.0, 1.0)).pow(2.2)
    val shown = if (u > 0 && u < 1.05) smoothstep(0.0, 0.06, u) * (1 - smoothstep(0.8, 1.05, u)) else 0.0
    val warm = smoothstep(0.0, 0.1, u) * (1 - smoothstep(0.95, 1.7, u))
    val filled = smoothstep(0.5, 0.78, u) * (1 - smoothstep(0.95, 1.65, u))

    /** The shine across the word. */
    val shine = (u - 0.55) / 0.5
}

/** Time through Begin's run (0 … 1): the light arrived at ~320 dp/s (a pass of 0.75 s) and the run takes 1.5 s. */
private val Lit.run: Double get() = pass * 0.75 / 1.5

/**
 * The light as Begin shows it: only its passage, while anything of it shows (its run from 0 until it has settled at
 * 1.7), so light that has gone by compares equal to none and Begin isn't composed again for it.
 */
internal val Lit.onBegin: Lit get() = if (run > 0 && run < 1.7) Lit(pass = pass) else Lit()

/** Begin's word, in capitals as iOS writes it (Cinzel draws lower case as small capitals). */
private const val BEGIN = "BEGIN"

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
