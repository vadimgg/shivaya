package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role

/**
 * A tap that TalkBack reads as one control whatever it holds (iOS: `.accessibilityElement(children: .ignore)` with a
 * label and a hint): it reads `label` as `role` (a button), and says `hint` for what a tap does when it has one. While
 * not `enabled`, it takes no taps and reads as disabled.
 */
internal fun Modifier.accessibleButton(
    label: String,
    hint: String? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier =
    clickable(enabled = enabled, onClick = onClick).clearAndSetSemantics {
        contentDescription = label
        this.role = role
        if (enabled) onClick(hint) { onClick(); true } else disabled()
    }
