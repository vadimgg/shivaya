package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashTuning
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.ShivaGusts
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.seconds

/**
 * The light over the start screen's title and controls (iOS: StartScreenLight): on Aum's screen, each resting drop's
 * glints running into the title, the thread drawing it out of the letters and its landing's light spreading down to
 * the controls; on Shiva's, each gust's moonlight; while the chant changes, the wave's. When light is passing it says
 * so (`state`), so the title and controls are drawn each frame only then (SetupScreen), and between, the last frame
 * stands. Its times are the start screen's clock (frameSeconds); Aum's drop times are aum.json's (`timings`),
 * and Kailash's summit, where the gusts' light leaves from, kailash.json's (`kailash`).
 */
internal class StartScreenLight(
    private val change: ChantSwitch,
    private val timings: AumTuning.Timings,
    private val kailash: KailashTuning,
) {
    /** Whether light is passing over the title and controls. */
    enum class State { IDLE, LIT }

    /** What the schedule runs from: restarted when the chant, its clocks or a change of chant begin. */
    data class Schedule(
        val chant: Chant,
        val restingSince: Double,
        val gustsFrom: Double,
        val changeTappedAt: Double?,
    )

    /**
     * The light at one moment: the title's (its glints gathering, the light pouring down through it), the thread's,
     * and at any height on the screen, the controls'.
     */
    class Moment internal constructor(
        val gather: Double = 0.0,
        val pour: Double = 0.0,
        /** Seconds from the moment the current or coming drop gathers, while the thread of light shows; null otherwise. */
        val thread: Double? = null,
        private val since: Double,
        private val change: Double,
        private val gust: Double,
        private val landed: Double?,
        private val wave: ChantChange,
        private val kailash: KailashTuning,
    ) {
        /**
         * The light at a control `atY` down the screen (a fraction of its height): the brightest of a landing's, the
         * changing wave's and a gust's.
         */
        fun light(atY: Double): Lit {
            val light = controlLight(atY, since, change, landed, wave)
            if (gust < 0) return light
            val passing = lit(since = gust, arrive = ShivaGusts.arrival(atY, kailash))
            return if (passing.glow > light.glow) passing else light
        }
    }

    var state by mutableStateOf(State.IDLE)
        private set

    private val isAum: Boolean get() = change.chant == Chant.AUM_NAMAH_SHIVAYA

    val schedule: Schedule
        get() = Schedule(change.chant, change.restingSince, change.gustsFrom, change.handoff?.tappedAt)

    /** The light at `at` (the start screen's clock), for a change of chant's `wave`. */
    fun moment(at: Double, wave: ChantChange): Moment {
        val since = at - change.restingSince
        val drop = if (isAum || change.hasSwitchDrop) dropLight(timings, since, only = change.tappedDrop) else null
        return Moment(
            gather = drop?.gather ?: 0.0, pour = drop?.pour ?: 0.0, thread = drop?.thread, since = since,
            change = change.time(at), gust = change.gustAge(at), landed = drop?.landed, wave = wave, kailash = kailash,
        )
    }

    /**
     * Follows the light, `LIT` while it passes and `IDLE` between: from just before each of Aum's drops gathers until
     * its landing's light has settled on Begin, and through each of Shiva's gusts. While the chant changes, it ends:
     * every frame is drawn then. Run for each `schedule`.
     */
    suspend fun follow() {
        while (currentCoroutineContext().isActive && change.handoff == null) {
            val origin = if (isAum) change.restingSince else change.gustsFrom
            val (now, until) = if (isAum) dropLight(timings, since = frameSeconds() - origin)
            else gustLight(since = frameSeconds() - origin)
            state = now
            val since = frameSeconds() - origin
            delay(maxOf(until - since, 0.05).seconds)
        }
        state = State.IDLE
    }

    /** The title's light, the last landing time and the thread phase for one sample of the drop schedule. */
    data class DropLight(val gather: Double, val pour: Double, val landed: Double?, val thread: Double?)

    /** Whether light is passing, and until when (seconds on the clock it was asked on). */
    data class Passing(val state: State, val until: Double)

    companion object {
        /** Aum's light `since` seconds into the screen, and until when it lasts. */
        fun dropLight(timings: AumTuning.Timings, since: Double): Passing {
            val drops = KindleLight.restingDrops(timings, since)
            // a landing's light reaches Begin (on the tallest screens, ~1.7 s below the linga) and settles over 2.8 s
            val settled = timings.restingDropTime + 0.15 + 1.7 + 2.8 + 0.1
            val gathers = timings.restingGather + 0.03   // the title's glints run in this long before a drop leaves
            val next = drops.next
            val last = drops.last
            if (next != null && since >= next - gathers) return Passing(State.LIT, next + settled)
            if (last != null && since < last + settled) return Passing(State.LIT, last + settled)
            return Passing(State.IDLE, (next ?: Double.POSITIVE_INFINITY) - gathers)
        }

        /** Shiva's light `since` seconds into its gusts, and until when it lasts. */
        fun gustLight(since: Double): Passing {
            val (last, next) = ShivaGusts.around(since)
            if (last != null && since < last + ShivaGusts.span) return Passing(State.LIT, last + ShivaGusts.span)
            return Passing(State.IDLE, next)
        }

        // The light of the drops

        /**
         * The title's light, the last landing time and the thread phase for the same sample of the drop schedule (or
         * `only` the drop carrying a change of chant).
         */
        fun dropLight(timings: AumTuning.Timings, since: Double, only: KindleLight.RestingDrop?): DropLight {
            val drops = KindleLight.restingDrops(timings, since, only)
            // the glints run in over half a second (eased), the light flows down through the Devanagari as they meet,
            // and the drop leaves at once
            val lead = timings.restingGather
            val gather = drops.next?.let { smoothstep(it - lead, it - lead + 0.5, since) } ?: 0.0
            // Keep the title's pour on the departing slot until the tapped drop has fallen.
            val pour = (only?.setOff ?: drops.next)?.let {
                smoothstep(it - 0.2, it - 0.04, since) * (1 - smoothstep(it + 0.02, it + 0.3, since))
            } ?: 0.0
            val landed = drops.last?.let { it + timings.restingDropTime }
            val thread = threadPhase(since, last = drops.last, next = drops.next)
            return DropLight(if (gather < 1) gather else 0.0, pour, landed, thread)
        }

        /**
         * Seconds from the moment the current or coming drop gathers (negative before it), while it matters for the
         * thread of light that draws it out of the letters; null otherwise.
         */
        fun threadPhase(since: Double, last: Double?, next: Double?): Double? {
            if (last != null && since - last < 0.6) return since - last
            if (next == null || since - next <= -0.5) return null
            return since - next
        }

        /**
         * The brighter of the landing's light and the switching wave at this control. The wave's size is the screen's
         * in dp, as iOS's is in points.
         */
        fun controlLight(atY: Double, since: Double, change: Double, landed: Double?, wave: ChantChange): Lit {
            val landing = reached(since, landed, at = (atY - Stage.kindleY) * wave.size.height)
            val passing = if (change < ChantSwitch.glowDuration) lit(since = change, arrive = wave.arrival(atY)) else Lit()
            return if (passing.glow > landing.glow) passing else landing
        }

        /**
         * A landing's light reaching something `at` dp from the linga's foot, spreading out at 320 dp a second: `glow`,
         * how it warms as the light arrives and settles again over a couple of seconds; `pass`, the light passing
         * through it (0 … 1, nothing outside).
         */
        fun reached(since: Double, landed: Double?, at: Double): Lit {
            if (landed == null) return Lit()
            return lit(since, arrive = landed + 0.15 + maxOf(at, 0.0) / 320)
        }

        /** Light arriving at something at `arrive`: it warms, a band passes through it, and it settles again. */
        fun lit(since: Double, arrive: Double): Lit = Lit(
            glow = smoothstep(arrive, arrive + 0.3, since) * (1 - smoothstep(arrive + 0.6, arrive + 2.8, since)),
            pass = (since - arrive) / 0.75,
        )
    }
}
