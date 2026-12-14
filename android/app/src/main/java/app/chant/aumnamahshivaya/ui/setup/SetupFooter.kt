package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.ChantIcon
import app.chant.aumnamahshivaya.ui.components.Feedback
import app.chant.aumnamahshivaya.ui.components.SensoryFeedback
import app.chant.aumnamahshivaya.ui.components.dissolve
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion

/** Which word the footer's link shows: Settings, or Back from Settings or the count panel. */
internal enum class LinkShows { SETTINGS, BACK }

/**
 * The footer's link, Settings ⇄ Back (iOS: SettingsLink): the one lifts and dissolves (its gear turning away) as the
 * other gathers in its place from below; going back, the same downward. Each is centred on its own, like the chant's
 * name as it changes, with a soft tap (iOS: `.impact(flexibility: .soft, intensity: 0.45)`). Settings can't be opened
 * while the chant changes (`enabled`).
 */
@Composable
internal fun SettingsLink(shows: LinkShows, modifier: Modifier, enabled: Boolean, toggle: () -> Unit) {
    val ink = LocalInk.current
    val open = shows == LinkShows.BACK
    val settingsGone = animateFloatAsState(
        if (open) 1f else 0f, SettingsMotion.link(if (open) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING),
        label = "settingsWord",
    )
    val backGone = animateFloatAsState(
        if (open) 0f else 1f, SettingsMotion.link(if (open) SettingsMotion.Way.COMING else SettingsMotion.Way.GOING),
        label = "backWord",
    )
    SensoryFeedback(shows, Feedback.SOFT_IMPACT)
    val label = if (open) "Back" else "Settings"
    val color = ink.accent(Tokens.Emphasis.Accent.normal)
    val icon = with(LocalDensity.current) { 18.sp.toDp() }
    Box(
        modifier
            .heightIn(min = Metrics.footerHeight.dp)
            .clickable(enabled = enabled, onClick = toggle)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { toggle(); true } else disabled()
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.dissolve({ settingsGone.value }, rise = 10f, spread = 0.08f, blur = 3f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChantIcon(ChantIcon.Symbol.SETTINGS, icon, color, Modifier.graphicsLayer { rotationZ = 90 * settingsGone.value })
            InkText("Settings", Tokens.Typography.label, color)
        }
        Row(
            Modifier.dissolve({ backGone.value }, rise = -10f, spread = 0.08f, blur = 3f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChantIcon(
                ChantIcon.Symbol.CHEVRON_LEFT, icon, color, Modifier.graphicsLayer { translationX = 8.dp.toPx() * backGone.value },
            )
            InkText("Back", Tokens.Typography.label, color)
        }
    }
}
