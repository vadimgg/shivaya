package app.chant.aumnamahshivaya.ui.opening

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KindlePlacement
import app.chant.aumnamahshivaya.theme.Color
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * The intro's layer over the window's screens (Intro): black over the screen beneath until it can show, and over it,
 * the splash's picture of Aum's rim, added as light (it never covers what lies beneath). First exactly the splash's,
 * where the splash showed it, so the window takes over without a seam; then taking in light and breathing (its rim
 * brighter, a soft glow around it and a glint on its crown, where the drops land), and leaving: gliding and growing
 * onto the start screen's rim, the glow settling, or rising away. Drawn on the display's frames while it runs, reading
 * the intro's time as it is drawn: nothing is composed or laid out again on its way. Takes the screen's touches until
 * it has gone. `screen` says which screen lies beneath (null until the screens are there).
 */
@Composable
internal fun IntroOverlay(intro: Intro, screen: () -> Intro.Screen?) {
    val context = LocalContext.current
    // Aum's numbers (bundled, read already by the service): where the start screen draws the rim, and its crown
    val aum = remember { AumTuning.current(context.assets) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // the splash's square in the system's own density, as the splash draws it (the screens' is DesignScale's)
    val look = remember(aum) { Look(aum, SPLASH_SQUARE * context.resources.displayMetrics.density) }

    // the display's frames, while the intro runs
    LaunchedEffect(intro) {
        while (!intro.isDone) withFrameNanos { intro.now = it / 1e9 }
    }
    LaunchedEffect(intro) {
        intro.run(screen) { beneath, skyShown -> landing(beneath, skyShown, aum, size) }
    }
    // the splash goes once the intro has drawn its picture in its place (two frames on: drawn, then shown)
    LaunchedEffect(intro) {
        snapshotFlow { intro.startedAt != null && intro.pictures != null }.first { it }
        repeat(2) { withFrameNanos {} }
        intro.pictureShown()
    }
    // a window opened without a splash handing over (a launch that shows none): the intro begins by itself
    LaunchedEffect(intro) {
        repeat(2) { withFrameNanos {} }
        delay(NO_SPLASH_WAIT_MILLISECONDS)
        intro.beginWithoutSplash()
    }
    Spacer(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            // the screen beneath takes no touch until the intro has gone
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }
            .drawBehind { look.draw(this, intro) },
    )
}

/** How the intro lands on the screen beneath: on Aum's start screen's rim, once its sky has drawn it; else it fades. */
private fun landing(screen: Intro.Screen, skyShown: Boolean, aum: AumTuning?, size: IntSize): Intro.Landing {
    val start = screen as? Intro.Screen.Start
    if (start?.chant != Chant.AUM_NAMAH_SHIVAYA || !skyShown || aum == null || size == IntSize.Zero) {
        return Intro.Landing.Fade(holds = start != null)
    }
    val (center, side) = KindlePlacement.onScreen(
        aum, aum.splashRim, size.width.toDouble(), size.height.toDouble(), Stage.kindleY,
    )
    return Intro.Landing.Rim(center, side.toFloat())
}

/**
 * The intro's look at each frame: the veil, the picture where it stands, and its light (IntroTimeline's glow: the rim
 * brightened, its glow and its crown's glint).
 */
private class Look(aum: AumTuning?, private val splashSide: Float) {
    /** The crown, where the drops land, from the square's centre in its sides (aum.json's dropImpact). */
    private val crown: Offset = aum?.let {
        Offset(
            ((it.dropImpact[0] - it.splashRim.center[0]) / it.splashRim.side).toFloat(),
            ((it.dropImpact[1] - it.splashRim.center[1]) / it.splashRim.side).toFloat(),
        )
    } ?: Offset(0f, -0.11f)

    /** The glint's colour: the light passing over Aum's lettering. */
    private val glint = Color(Tokens.Color.AumNamahShivaya.glint)

    fun draw(scope: DrawScope, intro: Intro) = with(scope) {
        val now = intro.now
        val leaving = intro.leaving
        val started = intro.startedAt != null
        val time = intro.time(now)
        val since = leaving?.let { time - it.at }?.takeIf { it >= 0 }
        val landing = leaving?.landing

        // black over the screen beneath, until the screen can show: a start screen holds its own sky and lines (the
        // veil goes as the intro leaves); any other fades in beneath it
        val veil = when {
            since == null -> 1f
            intro.reduced -> 1 - IntroTimeline.reducedFade(since).toFloat()
            landing is Intro.Landing.Fade && !landing.holds -> 1 - IntroTimeline.screenFade(since).toFloat()
            else -> 0f
        }
        if (veil > 0) drawRect(Color.Black, alpha = veil)

        val pictures = intro.pictures ?: return
        val splash = intro.splash ?: Intro.SplashPicture(scope.center, splashSide)
        var center = splash.center
        var side = splash.side
        var shown = if (started && intro.fadesIn && !intro.reduced) IntroTimeline.fadeIn(time).toFloat() else 1f
        val glow = when {
            !started || intro.reduced || !intro.entrance -> 0.0
            since == null || leaving == null -> IntroTimeline.glow(time)
            else -> IntroTimeline.leavingGlow(leaving.glow, leaving.slope, since)
        }.toFloat()
        if (since != null) when {
            intro.reduced -> shown = 1 - IntroTimeline.reducedFade(since).toFloat()
            // onto the start screen's rim, the live rim taking over once it has landed
            landing is Intro.Landing.Rim -> {
                val glided = IntroTimeline.glide(since).toFloat()
                center = lerp(splash.center, landing.center, glided)
                side = lerp(splash.side, landing.side, glided)
                shown *= 1 - IntroTimeline.crossfade(since).toFloat()
            }
            // its light rising away, spreading as it goes
            landing is Intro.Landing.Fade -> {
                val risen = IntroTimeline.dissolve(since).toFloat()
                side *= 1 + DISSOLVE_GROWTH * risen
                center -= Offset(0f, DISSOLVE_RISE * splash.side * risen)
                shown *= 1 - risen
            }
        }
        if (shown <= 0f) return
        side *= 1 + BREATH_GROWTH * glow
        picture(pictures.rim, center, side, shown)
        if (glow <= 0f) return
        picture(pictures.rim, center, side, shown * LIFT * glow)                       // the rim brighter
        picture(pictures.glow, center, side * (1 + GLOW_SPREAD * glow), shown * GLOW * glow)
        val at = center + crown * side
        val radius = CROWN_RADIUS * side
        val light = shown * CROWN * glow
        drawCircle(
            Brush.radialGradient(
                0f to glint.copy(alpha = light), 0.3f to glint.copy(alpha = 0.35f * light), 1f to Color.Transparent,
                center = at, radius = radius,
            ),
            radius = radius, center = at, blendMode = BlendMode.Plus,
        )
    }

    /** `image` added as light, its square (the middle two thirds) on `side` px at `center`, at `alpha`. */
    private fun DrawScope.picture(image: ImageBitmap, center: Offset, side: Float, alpha: Float) {
        val drawn = side * IntroPictures.PICTURE_OVER_SQUARE
        val scale = drawn / image.width
        withTransform({
            translate(center.x - drawn / 2, center.y - drawn / 2)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawImage(image, alpha = alpha.coerceIn(0f, 1f), blendMode = BlendMode.Plus)
        }
    }
}

/** The square every splash shows its picture in (dp): the circle of an icon without a background (splash_rim.png). */
private const val SPLASH_SQUARE = 192

/** How long a window that has drawn waits for its splash to hand over before the intro begins by itself. */
private const val NO_SPLASH_WAIT_MILLISECONDS = 1_000L

// The rim's light at its brightest (glow 1): drawn again over itself, a glow around it a little wider than the
// picture, a small glint on its crown, and the whole a little larger, as if breathing in. Warm, never blown out: the
// rim's gold stays gold.
private const val LIFT = 0.55f
private const val GLOW = 0.45f
private const val GLOW_SPREAD = 0.05f
private const val CROWN = 0.35f
private const val CROWN_RADIUS = 0.12f
private const val BREATH_GROWTH = 0.025f

/** Rising away: how much larger the picture grows, and how far it rises (of its side). */
private const val DISSOLVE_GROWTH = 0.12f
private const val DISSOLVE_RISE = 0.08f
