package app.chant.aumnamahshivaya.ui.setup.change

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.graphics.KindleLight

/** A change of chant under way: from which chant, when it was tapped, how it sets off, and where it has got to. */
internal data class Handoff(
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
