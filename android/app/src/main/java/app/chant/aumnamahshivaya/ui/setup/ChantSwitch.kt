package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.BlizzardPlayback
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.ShivaGusts
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * The change of chant on the start screen, and the screen's own clocks (iOS: ChantSwitch). A tap on the name begins it:
 * from Aum, its drop falls and Shiva's picture opens from the crown; from Shiva, a gust of snow crosses Kailash and the
 * golden rim emerges beneath it. The title crosses over, the tones ease to the new chant's, and the glow settles. Its
 * phases run here, on their own clock, apart from the screen that draws them (SetupScreen, ChantChange.kt).
 *
 * Its times are seconds on one monotonic clock (frameSeconds: System.nanoTime, the clock of the display's frames), as iOS's
 * are Dates. Its state is Compose state, read by the screen as iOS's views read an @Observable; its phases run as
 * coroutines in `scope`, the start screen's, each change ending as soon as another takes its place, the start screen
 * leaves, or the session leaves the start screen (iOS's `isCurrent`).
 */
internal class ChantSwitch(
    private val controls: ChantControls,
    private val timings: AumTuning.Timings,
    private val scope: CoroutineScope,
    /** Shiva's snow, made as it is first needed (BlizzardPlayback.create; null if it can't be). */
    private val snow: () -> BlizzardPlayback?,
    /** The start screen's clock (frameSeconds; a test's own). */
    private val clock: () -> Double = ::frameSeconds,
) {
    /** A change of chant under way: from which chant, when it was tapped, how it sets off, and where it has got to. */
    data class Handoff(
        val from: Chant,
        val tappedAt: Double,
        val departure: Departure,
        val phase: Phase,
        /** How long Aum's resting drop takes to fall (aum.json's, iOS's KindleLight.restingDropTime). */
        private val restingDropTime: Double,
        val outgoingPlayback: Playback = Playback.PLAYING,
    ) {
        /**
         * Dropping: Aum's drop falls toward the stone. Gathering: the snow gathers over Shiva's picture. Revealing: the
         * new chant's picture opens and its title gathers. Settled: the picture is open and its glow settles.
         */
        sealed interface Phase {
            data object Dropping : Phase
            data object Gathering : Phase
            data object Revealing : Phase
            data class Settled(val at: Double) : Phase
        }

        /**
         * How the change sets off. From Aum, a drop (one already on its way, or one the tap releases), whose landing
         * opens Shiva's picture from the crown; from Shiva, the snow.
         */
        sealed interface Departure {
            data class Drop(val drop: KindleLight.RestingDrop, val setsOffAt: Double) : Departure
            data object Snow : Departure
        }

        val dropAt: Double?
            get() = when (departure) {
                is Departure.Drop -> departure.setsOffAt
                Departure.Snow -> null
            }
        val revealAt: Double get() = dropAt?.let { it + restingDropTime } ?: tappedAt
        val effect: ChantChange.Effect
            get() = when (departure) {
                is Departure.Drop -> ChantChange.Effect.CROWN
                Departure.Snow -> ChantChange.Effect.SNOW
            }
        val titleAt: Double get() = revealAt + effect.titleDelay
        val isActive: Boolean get() = phase !is Phase.Settled
    }

    /** The last chant the start screen showed, for while the session has left it (its screen fading out). */
    private var shownChant: Chant = (controls.phase.value as? ChantSession.Phase.Setup)?.plan?.chant
        ?: Chant.AUM_NAMAH_SHIVAYA

    /** The start screen's chant: the session's plan's (the last shown, while the session has left the start screen). */
    val chant: Chant
        get() = (controls.phase.value as? ChantSession.Phase.Setup)?.plan?.chant ?: shownChant

    var handoff by mutableStateOf<Handoff?>(null)
        private set
    var blizzard by mutableStateOf<BlizzardPlayback?>(null)
        private set

    /** Whose tones the lettering takes: the chant's, eased to the other's as it changes (SetupScreen eases them). */
    var tone by mutableStateOf(chant)
        private set

    /** Since when Aum's resting rim has shown: its drops follow from it. */
    var restingSince by mutableDoubleStateOf(clock())
        private set

    /** Since when Shiva's gusts have come (ShivaGusts). */
    var gustsFrom by mutableDoubleStateOf(restingSince)
        private set

    /**
     * When Aum's name was tapped while its last drop was still playing out: the change waits for that drop to finish
     * (`tap`), and begins then. Null with no tap waiting.
     */
    var queuedAt by mutableStateOf<Double?>(null)
        private set

    private var running: Job? = null
    private var queued: Job? = null

    private val isAum: Boolean get() = chant == Chant.AUM_NAMAH_SHIVAYA

    /** A change under way, until its picture has settled. */
    val isActive: Boolean get() = handoff?.isActive == true

    /** A change under way, or one waiting for Aum's drop to play out: the start screen's other controls wait for it. */
    val isBusy: Boolean get() = isActive || queuedAt != null

    /** The chant whose title is dissolving as the new one gathers. */
    val leaving: Chant? get() = handoff?.takeIf { it.phase == Handoff.Phase.Revealing }?.from

    /** Aum's tapped drop, while it is on its way. */
    val hasSwitchDrop: Boolean get() = isActive && handoff?.dropAt != null
    val beginBlocked: Boolean
        get() = queuedAt != null || hasSwitchDrop || handoff?.phase == Handoff.Phase.Gathering

    /** The drop carrying the change, on the resting rim's clock: Aum's picture shows it alone. */
    val tappedDrop: KindleLight.RestingDrop? get() = (handoff?.departure as? Handoff.Departure.Drop)?.drop

    val effect: ChantChange.Effect get() = handoff?.effect ?: ChantChange.Effect.CROWN

    /** The snow is crossing the screen. */
    val isSnowing: Boolean get() = isActive && handoff?.effect == ChantChange.Effect.SNOW

    /** When Shiva's picture began to open from the crown, while it does. */
    val crownRevealAt: Double?
        get() = handoff?.takeIf { it.isActive && it.effect == ChantChange.Effect.CROWN }?.revealAt

    /** The pictures drawn: the chant's, or both while one gives way to the other. */
    val pictures: List<Chant>
        get() {
            val handoff = handoff?.takeIf { it.isActive } ?: return listOf(chant)
            return listOf(handoff.from, handoff.from.other)
        }

    /** Holds the outgoing scene once its part is finished, and readies Aum's rim under the snow. */
    fun picturePlayback(chant: Chant): Playback {
        val current = handoff?.takeIf { it.isActive } ?: return Playback.PLAYING
        return when {
            chant == current.from -> current.outgoingPlayback
            current.effect == ChantChange.Effect.SNOW || current.phase == Handoff.Phase.Revealing -> Playback.PLAYING
            else -> Playback.PAUSED
        }
    }

    fun appeared() {
        restingSince = clock()
        gustsFrom = restingSince
    }

    /**
     * The app's intro gives way to this screen at `at` (frameSeconds), its picture of Aum's rim having glided onto the
     * screen's (Intro): the rim is then fully risen, and its drops follow from there, as after its own rise.
     */
    fun openedAt(at: Double) {
        // TODO: [numbers] Reading the rise from KindleLight here is the right direction (ui.setup → graphics), but the
        //  number itself is an Android-only constant: KindleLight.RESTING_RISE (3.5) and the literal 3.5 of the first
        //  resting drop's set-off in KindleLight.restingDrops are one number ("fully risen as the first drop sets off"),
        //  and iOS writes it as two literals (KindleLight.swift's `smoothstep(0, 3.5, since)` and `setOff = 3.5`). Add
        //  `restingRise` to aum.json's timings (AumTuning.Timings on both), read here as `timings.restingRise` (this
        //  class already holds `timings`) and by both KindleLights, and drop RESTING_RISE.
        restingSince = at - KindleLight.RESTING_RISE
        gustsFrom = restingSince
    }

    /** The start screen has gone: the change ends, and the snow's player is let go (iOS: reset, its player freed with it). */
    fun disappeared() {
        running?.cancel()
        queued?.cancel()
        queuedAt = null
        blizzard?.release()
        blizzard = null
    }

    /** Readies Shiva's snow before it is needed. */
    fun prepareSnow() {
        if (blizzard == null) blizzard = snow()
    }

    /** Seconds into the change for the controls' light (60, long past, with none under way). */
    fun time(at: Double): Double {
        val handoff = handoff
        if (handoff == null || handoff.phase == Handoff.Phase.Dropping) return 60.0
        if (handoff.effect == ChantChange.Effect.CROWN) return at - handoff.revealAt
        val phase = handoff.phase
        if (phase is Handoff.Phase.Settled) return handoff.effect.duration + (at - phase.at)
        return blizzard?.elapsed ?: 0.0
    }

    /** Seconds into the title's change, at the effect's pace (60, long past, while the snow is still gathering). */
    fun titleTime(at: Double): Double =
        if (handoff?.phase == Handoff.Phase.Gathering) 60.0 else (time(at) - effect.titleDelay) / effect.titlePace

    /**
     * Seconds since Shiva's latest gust rose, while its light lasts (ShivaGusts); −1 otherwise, and while the chant is
     * changing.
     */
    fun gustAge(at: Double): Double {
        if (isAum || handoff != null) return -1.0
        return ShivaGusts.age(at - gustsFrom)
    }

    /**
     * A tap on the name: changes to the other chant, unless a change is under way. (Aum's title can take a tap once it
     * is fully visible, even while the snow is fading.) While Aum's last drop is still playing out (landed, its light
     * not yet folded back down to the rim), the tap waits for it: the drop finishes as it would have, untouched, and
     * the change then begins as from a tap on the rim alone (`queuedAt`). Further taps while it waits do nothing.
     */
    fun tap() {
        // TODO: [parity] iOS's ChantSwitch.tap still cuts a drop that is playing out short for a new one: give it
        //  this wait.
        if (controls.phase.value !is ChantSession.Phase.Setup || queuedAt != null) return
        val at = clock()
        val current = handoff
        if (current != null && current.isActive) {
            val blizzard = blizzard
            if (current.from != Chant.SHIVA_SHIVA || blizzard == null ||
                blizzard.elapsed < current.effect.titleDelay + titleGatheredAt * current.effect.titlePace
            ) return
        } else if (isAum && dropPlayingOut(at) != null) {
            queue(at)
            return
        }
        begin(at)
    }

    /**
     * When Aum's last drop will have played out (the start screen's clock), while it is playing out at `at`; null
     * otherwise, and while another is on its way (that one carries the change, `departure`).
     */
    private fun dropPlayingOut(at: Double): Double? {
        val since = at - restingSince
        if (KindleLight.restingDropOnItsWay(timings, since) != null) return null
        return KindleLight.restingDropPlayingOut(timings, since)?.let { restingSince + it }
    }

    /** Holds a tap on Aum's name, made at `at`, until its last drop has played out; then the change begins. */
    private fun queue(at: Double) {
        queuedAt = at
        queued = scope.launch {
            try {
                while (true) {
                    val done = dropPlayingOut(clock()) ?: break
                    delay(maxOf(done - clock(), 0.001).seconds)
                }
            } finally {
                queuedAt = null
            }
            if (controls.phase.value is ChantSession.Phase.Setup) begin(clock())
        }
    }

    /** Sets the change to the other chant off, for a tap at `at`. */
    private fun begin(at: Double) {
        val phase = if (isAum) Handoff.Phase.Dropping else Handoff.Phase.Gathering
        val departure = if (isAum) {
            blizzard?.reset()
            departure(forTapAt = at)
        } else {
            prepareSnow()
            blizzard?.start()
            Handoff.Departure.Snow
        }
        val outgoing = if (departure == Handoff.Departure.Snow) Playback.PAUSED else Playback.PLAYING
        val cue = Handoff(chant, at, departure, phase, timings.restingDropTime, outgoing)
        handoff = cue
        // Bring up the rim under the gust. Its first idle drop still follows the clearing snow.
        if (phase == Handoff.Phase.Gathering) restingSince = at - 0.12
        running?.cancel()
        running = scope.launch { finish(cue) }
    }

    /**
     * The drop that carries a tap at `at` on Aum's screen: the one already on its way (gathering under the title or
     * falling) goes on unchanged and changes the chant as it lands; otherwise the tap releases one, after the title
     * thread's usual lead-in.
     */
    private fun departure(forTapAt: Double): Handoff.Departure {
        val since = forTapAt - restingSince
        val drop = KindleLight.restingDropOnItsWay(timings, since) ?: KindleLight.RestingDrop(setOff = since + 0.13, index = 0)
        return Handoff.Departure.Drop(drop, setsOffAt = restingSince + drop.setOff)
    }

    private fun reveal(cue: Handoff) {
        handoff = cue.copy(phase = Handoff.Phase.Revealing)
        shownChant = cue.from.other
        controls.selectChant(cue.from.other)
        tone = cue.from.other
    }

    private fun settle(at: Double) {
        handoff = handoff?.copy(phase = Handoff.Phase.Settled(at))
    }

    private suspend fun finish(cue: Handoff) {
        when (cue.effect) {
            ChantChange.Effect.CROWN -> finishCrown(cue)
            ChantChange.Effect.SNOW -> finishSnow(cue)
        }
    }

    private suspend fun finishCrown(cue: Handoff) {
        if (!wait(until = cue.titleAt, cue)) return
        reveal(cue)
        if (!wait(until = cue.revealAt + CROWN_SPLASH_TIME, cue)) return
        handoff = handoff?.copy(outgoingPlayback = Playback.PAUSED)
        if (!wait(until = cue.revealAt + cue.effect.duration + 0.05, cue)) return
        settle(clock())
        if (!wait(until = cue.revealAt + glowDuration, cue)) return
        handoff = null
        gustsFrom = clock()                                   // Kailash has settled: its gusts begin
    }

    private suspend fun finishSnow(cue: Handoff) {
        val started = blizzard?.wait(until = cue.effect.titleDelay) ?: false
        if (!isCurrent(cue)) return
        // Keep the incoming rim's first idle drop aligned with the actual movie start.
        restingSince = clock() - (blizzard?.elapsed ?: 0.0) - 0.12
        reveal(cue)
        if (started) {
            blizzard?.wait(until = cue.effect.duration)
            if (!isCurrent(cue)) return
        }
        val settledAt = clock()
        settle(settledAt)
        blizzard?.reset()
        if (!wait(until = settledAt + glowDuration - cue.effect.duration, cue)) return
        handoff = null
    }

    private suspend fun wait(until: Double, cue: Handoff): Boolean {
        delay(maxOf(until - clock(), 0.0).seconds)
        return isCurrent(cue)
    }

    /** Whether this change is still the one under way, on the start screen. */
    private suspend fun isCurrent(cue: Handoff): Boolean =
        currentCoroutineContext().isActive && handoff?.tappedAt == cue.tappedAt &&
            controls.phase.value is ChantSession.Phase.Setup

    companion object {
        /** The last small streaks have landed by this time after the drop reaches the crown. */
        private const val CROWN_SPLASH_TIME = 0.9

        /** How far into its change (at the effect's pace) the new title has gathered in full. */
        const val titleGatheredAt = 2.7

        /** From the new picture's reveal until the change's light has left the controls. */
        const val glowDuration = 8.0
    }
}
