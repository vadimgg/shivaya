package app.chant.aumnamahshivaya.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the glows are drawn (iOS: `.shadow(color:radius:)`): blurred copies on Android 12 and later (RenderEffect);
 * before it, each falls back to a stand-in (a text shadow, a radial gradient, a capsule's haze).
 */
internal enum class Glow {
    BLURRED, STAND_IN;

    companion object {
        val drawn: Glow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BLURRED else STAND_IN
    }
}

/**
 * Blurs the content as far as an iOS shadow of `radius` points spreads, for a glow drawn as a blurred copy beneath its
 * shape (Android 12 and later; before, it leaves the content as it is, so the copy is drawn only where Glow.drawn is
 * BLURRED).
 */
internal fun Modifier.shadowBlur(radius: Double): Modifier =
    if (Glow.drawn == Glow.BLURRED) blur((radius / SHADOW_SIGMA).dp, BlurredEdgeTreatment.Unbounded) else this

/** shadowBlur, its radius read as the layer is drawn (a glow spreading as light passes), as Modifier.blur's layer. */
internal fun Modifier.shadowBlur(radius: () -> Double): Modifier =
    if (Glow.drawn == Glow.BLURRED) graphicsLayer {
        val blur = (radius() / SHADOW_SIGMA).dp.toPx()
        renderEffect = if (blur > 0f) BlurEffect(blur, blur, TileMode.Decal) else null
        clip = false
    } else this

/**
 * A halo of light round something drawn sharp (`sharp`): the same drawn again beneath it, blurred by `radius` (as iOS's
 * shadow spreads), by `halo`, which is given the modifier that blurs it. Android 12 and later; before, the copy isn't
 * drawn and only the sharp shows. Inline, so both are composed where Halo is called.
 */
@Composable
internal inline fun Halo(radius: Dp, halo: @Composable (blur: Modifier) -> Unit, sharp: @Composable () -> Unit) {
    if (Glow.drawn == Glow.BLURRED) halo(Modifier.blur(radius, BlurredEdgeTreatment.Unbounded))
    sharp()
}

/**
 * A round glow's stand-in before Android 12: a radial gradient of `color` from the middle, reaching `radius` dp past
 * the round shape it is drawn behind. On Android 12 and later, nothing: the blurred copy glows.
 */
internal fun Modifier.roundGlowFallback(color: Color, radius: Double): Modifier =
    if (Glow.drawn == Glow.BLURRED) this else drawBehind {
        val reach = size.minDimension / 2 + radius.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, reach), reach)
    }

/**
 * A capsule's glow's stand-in before Android 12 (Begin's): a haze of `color` over the capsule it is drawn behind,
 * fading out `radius` dp past its edge (both read as it is drawn), the full colour only in its middle (CAPSULE_HAZE_STEPS capsules, each larger
 * and as faint, laid over each other). On Android 12 and later, nothing: the blurred copy glows.
 */
internal fun Modifier.capsuleGlowFallback(color: () -> Color, radius: () -> Double): Modifier =
    if (Glow.drawn == Glow.BLURRED) this else drawBehind {
        val haze = color()
        val step = haze.copy(alpha = haze.alpha / CAPSULE_HAZE_STEPS)
        val reach = radius().dp.toPx()
        for (i in 0 until CAPSULE_HAZE_STEPS) {
            val out = reach * i / (CAPSULE_HAZE_STEPS - 1)
            val box = Size(size.width + 2 * out, size.height + 2 * out)
            drawRoundRect(step, Offset(-out, -out), box, CornerRadius(box.minDimension / 2))
        }
    }

/** How many capsules a capsule's haze is laid in. */
private const val CAPSULE_HAZE_STEPS = 6

/**
 * Android blurs by about 0.58 of a blur's radius (Skia: sigma = 0.57735 r + 0.5), SwiftUI's shadow by about its whole
 * radius: iOS's radius is divided by this so a glow spreads as far as iOS's (the counts', CircleOfLight's).
 */
internal const val SHADOW_SIGMA = 0.57735
