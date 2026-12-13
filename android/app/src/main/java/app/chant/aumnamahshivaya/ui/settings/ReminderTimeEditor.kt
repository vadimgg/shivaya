package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.twoDigits
import app.chant.aumnamahshivaya.ui.components.CountNumeral
import app.chant.aumnamahshivaya.ui.components.NumberDial

/** Edits a local time in minutes after midnight. Each reel submits its value when it settles. */
@Composable
internal fun ReminderTimeEditor(minute: Int, set: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .semantics { contentDescription = "24-hour time" },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberDial(minute / 60, 0 until 24, "Hour", format = ::twoDigits) {
            set(it * 60 + minute % 60)
        }
        CountNumeral(":", Modifier.clearAndSetSemantics {}, near = 1.0)
        NumberDial(minute % 60, 0 until 60, "Minute", format = ::twoDigits) {
            set((minute / 60) * 60 + it)
        }
    }
}

/** The time as the editor and the Settings row show it. */
internal object ReminderTimeEditor {
    /** "07:00" for 420 minutes after midnight. */
    fun display(minute: Int): String = "${twoDigits(minute / 60)}:${twoDigits(minute % 60)}"
}
