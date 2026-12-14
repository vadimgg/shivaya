package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import app.chant.aumnamahshivaya.ui.components.NumberDial

/**
 * A new count set on dials, one for each digit. The count's own digits stay where it stood; the dials added before them
 * stand to their left, faint while they are zeros leading the count.
 */
@Composable
internal fun DigitDials(draft: CountDraft, set: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    @Composable
    fun dial(i: Int) {
        NumberDial(
            draft.digits[i], 0 until 10, placeName(draft.digits.size - i),
            emphasis = if (i < draft.firstSignificant) NumberDial.Emphasis.LEADING_ZERO else NumberDial.Emphasis.STANDARD,
            update = NumberDial.Update.WHILE_TURNING,
        ) { set(i, it) }
    }
    Layout(
        content = {
            Row { for (i in draft.lead until draft.digits.size) dial(i) }
            Row { for (i in 0 until draft.lead) dial(i) }
        },
        modifier,
    ) { (own, leading), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val ownDials = own.measure(loose)
        val leadingDials = leading.measure(loose.copy(maxWidth = Constraints.Infinity))
        // the count's own digits take its place; the leading dials stand to their left
        layout(ownDials.width, ownDials.height) {
            ownDials.place(0, 0)
            leadingDials.place(-leadingDials.width, 0)
        }
    }
}

private fun placeName(place: Int): String = when (place) {
    1 -> "Units"
    2 -> "Tens"
    3 -> "Hundreds"
    else -> "Thousands"
}
