package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import app.chant.aumnamahshivaya.ui.components.ClosingOverlay

/**
 * The start screen's count panel, opened by a tap on the chosen count. The count stays where it stood, the start
 * screen's lines give way as they do for Settings (the picture faint beneath the same veil), the measure's name and
 * estimate gather in the title's place, and the other counts unfold above and below the chosen one, a reel that turns
 * under the finger, choosing as it goes. Its actions take the chosen count off the list, or turn digits into dials to
 * set a count: a new one, or (a tap on the chosen count) a change to it. It is closed; open; setting a count on dials;
 * or closing, its lines folding back before SetupScreen lets it go.
 */
internal sealed interface CountPanel : ClosingOverlay<CountPanel> {
    data object Closed : CountPanel

    data object Open : CountPanel

    data class Setting(val draft: CountDraft) : CountPanel

    data object Closing : CountPanel

    /** Shown (open, or setting a count), rather than closed or going. */
    val isShown: Boolean
        get() = when (this) {
            Open, is Setting -> true
            Closed, Closing -> false
        }

    override val isClosing: Boolean get() = this == Closing
    override val gone: CountPanel get() = Closed
    override val closingTime: Double get() = CountPanelMotion.closed

    /** A step back: from the dials to the list, from the list to closing. */
    fun back(): CountPanel = when (this) {
        is Setting -> Open
        Open -> Closing
        Closed, Closing -> this
    }

    companion object {
        /**
         * Keeps the panel through a recreation of the screen (rememberSaveable), as Settings is kept: open, or setting a
         * count with its dials as they stood. Closing is kept as closed, its lines having gone with the old screen.
         */
        val Saver: Saver<CountPanel, Any> = listSaver(
            save = { panel ->
                when (panel) {
                    Closed, Closing -> listOf(Saved.CLOSED.name)
                    Open -> listOf(Saved.OPEN.name)
                    is Setting -> when (val purpose = panel.draft.purpose) {
                        CountDraft.Purpose.Adding -> listOf(Saved.ADDING.name, ArrayList(panel.draft.digits), panel.draft.lead)
                        is CountDraft.Purpose.Changing ->
                            listOf(Saved.CHANGING.name, ArrayList(panel.draft.digits), panel.draft.lead, purpose.count)
                    }
                }
            },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                fun draft(purpose: CountDraft.Purpose) = Setting(CountDraft(saved[1] as List<Int>, saved[2] as Int, purpose))
                when (Saved.valueOf(saved[0] as String)) {
                    Saved.CLOSED -> Closed
                    Saved.OPEN -> Open
                    Saved.ADDING -> draft(CountDraft.Purpose.Adding)
                    Saved.CHANGING -> draft(CountDraft.Purpose.Changing(saved[3] as Int))
                }
            },
        )
    }
}

/** What a saved count panel was: closed, open, or setting a count to add or to change one. */
private enum class Saved { CLOSED, OPEN, ADDING, CHANGING }

/**
 * A count being set on dials, one for each digit, the most significant first: a new count, or a change to one offered
 * already. The first `lead` dials stand to the left of where the count it began from stood, so that count's own digits
 * stay in place.
 */
internal data class CountDraft(val digits: List<Int>, val lead: Int, val purpose: Purpose) {
    /** What the count on the dials is for: adding a count, or putting it in place of `count`. */
    sealed interface Purpose {
        data object Adding : Purpose

        data class Changing(val count: Int) : Purpose
    }

    /** Begins at `count`, with dials for `places` digits. */
    constructor(from: Int, places: Int, purpose: Purpose) : this(
        List(maxOf(places - from.toString().length, 0)) { 0 } + from.toString().map { it - '0' },
        maxOf(places - from.toString().length, 0),
        purpose,
    )

    val value: Int get() = digits.fold(0) { value, digit -> value * 10 + digit }

    /** The first dial that isn't a leading zero (the last, when all are zeros). */
    val firstSignificant: Int get() = digits.indexOfFirst { it != 0 }.takeIf { it >= 0 } ?: digits.lastIndex

    /** The draft with dial `dial` set to `digit` (0 … 9, wrapping round). */
    fun set(dial: Int, digit: Int): CountDraft =
        copy(digits = digits.toMutableList().also { it[dial] = (digit % 10 + 10) % 10 })
}
