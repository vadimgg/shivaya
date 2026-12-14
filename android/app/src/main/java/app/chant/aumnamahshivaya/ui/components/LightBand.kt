package app.chant.aumnamahshivaya.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.TextStyle
import app.chant.aumnamahshivaya.theme.inkTracking
import kotlin.math.PI
import kotlin.math.sin

private val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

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
