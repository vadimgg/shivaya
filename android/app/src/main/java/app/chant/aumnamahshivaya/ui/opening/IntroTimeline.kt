package app.chant.aumnamahshivaya.ui.opening

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.Modifier
import app.chant.aumnamahshivaya.animation.EaseInOut
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.dissolve
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The intro's one timeline (Intro), in seconds from the moment it takes over from the system's splash, at the system's
 * animator duration scale (Intro divides the clock by it, so these are the times at 1×).
 *
 * The rim comes alive: it holds the splash's look for a moment and takes in light, its glow swelling to a peak
 * (`PEAK`). With the screen beneath ready by then, as it is on a quick start, it leaves from there: the glow settles to
 * none as the rim glides and grows onto the start screen's own, one gesture from the splash to the screen. Still
 * loading, it settles to a quiet glow (`ENTRANCE`) and breathes (`BREATH`, a slow swell and settle around that glow),
 * and leaves at the first natural point once the screen is ready: as it settles, or where a breath stands still (its
 * trough or peak) or just after one (`GRACE`), while it has hardly begun to move. Leaving, the glow settles to none from
 * wherever it is going; the screen's lines come in one after another as the rim travels (title, count, Begin, footer),
 * and once it has landed the live rim takes over from the picture in a crossfade. Everything is a function of the time
 * alone, so the intro can be drawn (and tested) from any moment.
 *
 * "Remove animations" (a duration scale of 0) keeps none of it: the splash's picture stays still until the screen is
 * ready, then fades into it (Tokens.Motion.reducedFade), the screen already whole beneath.
 */
internal object IntroTimeline {
    /** The splash's look, held a moment while the window settles in (its picture gives way to the intro's in it). */
    const val HOLD = 0.12

    /** The rim taking in light, to its brightest. */
    const val SWELL = 0.7

    /** The swell's peak, the soonest the intro leaves: however quick the load, the rim comes alive first. */
    const val PEAK = HOLD + SWELL

    /** From its brightest down to its quiet glow, while the screen still loads. */
    const val SETTLE = 0.5

    /** The entrance: the rim alive and settled to its quiet glow, breathing from here while the screen loads. */
    const val ENTRANCE = PEAK + SETTLE

    /** One breath while the screen loads: from the quiet glow up and back. It can leave at the peak or the trough. */
    const val BREATH = 2.4

    /** The quiet glow the entrance settles to, and each breath's trough (0 is the splash's look, 1 the swell's peak). */
    const val QUIET = 0.45

    /** A breath's peak. */
    const val BREATH_PEAK = 0.8

    /**
     * How soon after a still point (the entrance's end, a breath's trough or peak) the intro may still leave without
     * waiting for the next: the glow has hardly moved, and settles from where it is going.
     */
    const val GRACE = 0.3

    /** The rim's glide onto the start screen's, from the moment it leaves. */
    const val GLIDE = 1.1

    /** The glow settling to none as the rim leaves, so the picture lands as the start screen draws its rim. */
    const val GLOW_FADE = 1.0

    /** When the live rim begins to take over from the landed picture, and how long that takes. */
    const val CROSSFADE_AT = 1.1
    const val CROSSFADE = 0.45

    /** Over screens with no rim to land on: the picture's light rising away as the screen fades in. */
    const val DISSOLVE = 1.0
    const val SCREEN_FADE_AT = 0.1
    const val SCREEN_FADE = 1.1

    /** The start screen's lines (IntroLine), one after another from the title down, each taking `LINE`. */
    const val LINES_AT = 0.25
    const val LINE_STAGGER = 0.12
    const val LINE = 0.9

    /** With "Remove animations": the one crossfade into the screen. */
    const val REDUCED_FADE = Tokens.Motion.reducedFade

    /** From leaving until the start screen stands as it always does, its rim fully risen and the intro gone. */
    val LEAVING: Double = maxOf(CROSSFADE_AT + CROSSFADE, LINES_AT + (IntroLine.entries.size - 1) * LINE_STAGGER + LINE)

    /** The glide: setting off gently from the still rim, then a long, soft landing. */
    private val glideEasing = CubicBezierEasing(0.45f, 0f, 0.12f, 1f)

    /** A line coming in: quickly at first, settling slowly (as the start screen's lines come back from Settings). */
    private val lineEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /**
     * The rim's glow at `time` before it leaves: 0 at the splash's look, 1 at the swell's peak. Swelling and settling on
     * eased curves and breathing on a cosine, it never jumps, and stands still at the swell's peak, the entrance's end
     * and each breath's trough and peak.
     */
    fun glow(time: Double): Double {
        if (time <= ENTRANCE) {
            val swell = eased(time - HOLD, SWELL)
            val settle = eased(time - HOLD - SWELL, SETTLE)
            return swell - settle * (1 - QUIET)
        }
        val breath = (time - ENTRANCE) / BREATH
        return QUIET + (BREATH_PEAK - QUIET) * (0.5 - 0.5 * cos(2 * PI * breath))
    }

    /** How fast the glow is changing at `time` before it leaves (per second): 0 where it stands still. */
    fun glowSlope(time: Double): Double {
        if (time <= ENTRANCE) {
            val swell = easedSlope(time - HOLD, SWELL)
            val settle = easedSlope(time - HOLD - SWELL, SETTLE)
            return swell - settle * (1 - QUIET)
        }
        val breath = (time - ENTRANCE) / BREATH
        return (BREATH_PEAK - QUIET) * PI / BREATH * sin(2 * PI * breath)
    }

    /** The picture coming in as the rim takes in light, when the splash showed none (a splash without its icon). */
    fun fadeIn(time: Double): Double = eased(time, HOLD + SWELL)

    /**
     * The rim's glow `since` seconds after it left with the glow `from`, changing at `slope` (per second): settling to
     * none as it glides, carrying on smoothly from how it was going (a cubic from its value and slope to stillness at 0).
     */
    fun leavingGlow(from: Double, slope: Double, since: Double): Double {
        val u = (since / GLOW_FADE).coerceIn(0.0, 1.0)
        val settled = from * (2 * u * u * u - 3 * u * u + 1) + slope * GLOW_FADE * (u * u * u - 2 * u * u + u)
        return settled.coerceAtLeast(0.0)
    }

    /**
     * When the intro leaves, once the screen beneath is ready at `ready`: at the swell's peak, at once as the glow
     * settles from it (the glide sets off as it settles), at once if a breath stood still at most GRACE before, or at the
     * next point where a breath stands still (every half breath), so the glow never turns mid-swell.
     */
    fun leavesAt(ready: Double): Double {
        if (ready <= PEAK) return PEAK
        if (ready <= ENTRANCE) return ready
        val half = BREATH / 2
        val still = ENTRANCE + floor((ready - ENTRANCE) / half) * half
        return if (ready - still <= GRACE) ready else still + half
    }

    /** How far the rim has glided onto the start screen's, 0 … 1, `since` it left. */
    fun glide(since: Double): Double = glideEasing.transform(fraction(since, GLIDE)).toDouble()

    /** How far the live rim has taken over from the landed picture, 0 … 1. */
    fun crossfade(since: Double): Double = eased(since - CROSSFADE_AT, CROSSFADE)

    /** How far the picture's light has risen away over a screen with no rim to land on, 0 … 1. */
    fun dissolve(since: Double): Double = eased(since, DISSOLVE)

    /** How far a screen with no rim to land on has faded in, 0 … 1. */
    fun screenFade(since: Double): Double = eased(since - SCREEN_FADE_AT, SCREEN_FADE)

    /** How far `line` still is from its place (SettingsMotion's dissolve: 1 away, 0 in place), `since` the intro left. */
    fun lineAway(line: IntroLine, since: Double): Double {
        val start = LINES_AT + line.ordinal * LINE_STAGGER
        return 1 - lineEasing.transform(fraction(since - start, LINE)).toDouble()
    }

    /** With "Remove animations": how far the one crossfade into the screen has gone, `since` it began. */
    fun reducedFade(since: Double): Double = fraction(since, REDUCED_FADE).toDouble()

    private fun fraction(time: Double, duration: Double): Float = (time / duration).coerceIn(0.0, 1.0).toFloat()

    private fun eased(time: Double, duration: Double): Double = EaseInOut.transform(fraction(time, duration)).toDouble()

    /** How fast `eased` changes (per second), measured over a millisecond. */
    private fun easedSlope(time: Double, duration: Double): Double =
        (eased(time + 0.0005, duration) - eased(time - 0.0005, duration)) / 0.001
}

/**
 * The start screen's lines as they come in after the intro, in order from the top: the chant's name (with the drops'
 * thread beneath it), the count and its measures, Begin, and the footer's link. Each enters as the start screen's lines
 * come back from Settings: dissolved, then gathering into place (SettingsMotion's dissolve).
 */
internal enum class IntroLine(val rise: Float, val spread: Float, val blur: Float) {
    /** The name gathers in place, as a new chant's does. */
    TITLE(rise = 0f, spread = 0.12f, blur = 4f),

    /** The controls rise a little into place, as the rim rises into its. */
    COUNT(rise = -14f, spread = 0f, blur = 0f),
    BEGIN(rise = -14f, spread = 0f, blur = 0f),
    FOOTER(rise = -10f, spread = 0.08f, blur = 3f),
}

/** A start screen's line coming in after the intro (IntroLine), away until it leaves. */
internal fun Modifier.introLine(intro: Intro?, line: IntroLine): Modifier =
    if (intro == null) this else dissolve({ intro.lineAway(line) }, rise = line.rise, spread = line.spread, blur = line.blur)
