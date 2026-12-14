package app.chant.aumnamahshivaya.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit

/**
 * The screens laid out on the iPhone the theme was set for (402 × 874 pt, Tokens.Mantra.screenWidth), scaled to the
 * window, as the paintings and the mantra's words already are: the theme's sizes and gaps are in its points, so a phone
 * 360 dp wide shows the iPhone's proportions a little smaller, rather than the same lettering crowding a narrower
 * screen. Where the window is shorter for its width than the iPhone, its height sets the scale, so the start screen's
 * column still fits; a tablet's scale stops at `MAX_SCALE`.
 *
 * The lettering keeps to the theme's sizes whatever the system's font size: the chant's screens are one composition,
 * as the painting is, and a larger font would crowd the gaps around it, which don't grow with it. Settings, the one
 * screen that is read, follows the font size (ReadingSize).
 */
@Composable
internal fun DesignScale(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val system = LocalDensity.current
        val width = constraints.maxWidth / system.density
        val height = constraints.maxHeight / system.density
        val scale = minOf(width / DESIGN_WIDTH, height / DESIGN_HEIGHT).coerceIn(MIN_SCALE, MAX_SCALE).toFloat()
        val densities = remember(system, scale) {
            Densities(Density(system.density * scale), ReadingDensity(system, scale))
        }
        CompositionLocalProvider(LocalDensity provides densities.design, LocalDensities provides densities) {
            content()
        }
    }
}

/** Settings' rows: the lettering follows the system's font size, as the rest of the app's doesn't (DesignScale). */
@Composable
internal fun ReadingSize(content: @Composable () -> Unit) {
    val reading = LocalDensities.current?.reading ?: LocalDensity.current
    CompositionLocalProvider(LocalDensity provides reading, content = content)
}

/** Back to the theme's sizes within ReadingSize: a dial whose reel is spaced for its numbers at their own size. */
@Composable
internal fun DesignSize(content: @Composable () -> Unit) {
    val design = LocalDensities.current?.design ?: LocalDensity.current
    CompositionLocalProvider(LocalDensity provides design, content = content)
}

/** The screens' density, and the same with the system's font size, for reading. */
private class Densities(val design: Density, val reading: Density)

/**
 * The screens' density with the system's font size: its sp turned to dp as the system's are, non-linearly on Android 14
 * and later (large text grows less than small), and those dp scaled as the screens' are.
 */
private class ReadingDensity(private val system: Density, scale: Float) : Density {
    override val density = system.density * scale
    override val fontScale = system.fontScale
    override fun Dp.toSp(): TextUnit = with(system) { this@toSp.toSp() }
    override fun TextUnit.toDp(): Dp = with(system) { this@toDp.toDp() }
}

private val LocalDensities = staticCompositionLocalOf<Densities?> { null }

/** The iPhone 17 Pro's screen, in points: the theme's sizes and positions were set on it. */
private const val DESIGN_WIDTH = Tokens.Mantra.screenWidth
private const val DESIGN_HEIGHT = 874.0

private const val MIN_SCALE = 0.7
private const val MAX_SCALE = 1.3
