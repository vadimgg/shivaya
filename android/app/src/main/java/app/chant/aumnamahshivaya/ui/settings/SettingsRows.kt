package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.ReadingSize
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.ChantIcon
import app.chant.aumnamahshivaya.ui.components.MIN_TAP

/** A section: its name in the accent's capitals, a heading, then its rows, in the system's font size. */
@Composable
internal fun Group(title: String, order: Line, way: SettingsMotion.Way, content: @Composable ColumnScope.() -> Unit) {
    // in the system's font size, as the rest of the app's lettering isn't (DesignScale)
    ReadingSize {
        Column {
            InkText(
                title, Tokens.Typography.label, LocalInk.current.accent(Tokens.Emphasis.Accent.normal),
                Modifier
                    .padding(bottom = Metrics.sectionBottom.dp)
                    .settingsLine(way, order.ordinal)
                    .semantics { heading() },
            )
            content()
        }
    }
}

/**
 * A row: at least the row's height, a hairline rule beneath, and within it its label: its pieces in a line `spacing`
 * apart, at least a tap's height (iOS: `row` and `settingLabel`; a label's 8, a switch's 12). The whole row takes the
 * tap. `onLabelBounds` hears where the label stands (window px), for a menu's choices to open over it.
 */
@Composable
internal fun SettingRow(
    modifier: Modifier,
    spacing: Dp = 8.dp,
    onLabelBounds: (IntRect) -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val rule = LocalInk.current.accent(Emphasis.rule)
    Box(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val thickness = 0.5.dp.toPx()
                drawRect(rule, Offset(0f, size.height - thickness), Size(size.width, thickness))
            }
            .padding(vertical = Metrics.rowVertical.dp)
            .heightIn(min = Metrics.rowMinHeight.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = MIN_TAP)
                .onGloballyPositioned { onLabelBounds(it.boundsInWindow().roundToIntRect()) },
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The least room between a row's name and its value or switch, beside the row's spacing (iOS: Spacer(minLength: 8)). */
@Composable
internal fun RowScope.Gap() {
    Spacer(Modifier.width(8.dp))
}

/** A row's name, and beneath it, when it needs one, a line saying what it does. */
@Composable
internal fun Titled(title: String, caption: String?, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Metrics.captionSpacing.dp)) {
        InkText(title, Style.rowTitle, ink.light, align = TextAlign.Start)
        if (caption != null) Caption(caption)
    }
}

/** A quiet line saying what a row does, or why it can't. */
@Composable
internal fun Caption(text: String) {
    InkText(
        text, Tokens.Typography.caption, LocalInk.current.light.copy(alpha = Tokens.Emphasis.Text.quiet.toFloat()),
        align = TextAlign.Start,
    )
}

/** A row's value at its right, in the accent, with the chevrons saying a tap changes it. */
@Composable
internal fun SettingValue(value: String) {
    val ink = LocalInk.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InkText(value, Tokens.Typography.soft, ink.accent, align = TextAlign.End)
        ChantIcon(
            ChantIcon.Symbol.UNFOLD_MORE, with(LocalDensity.current) { 15.sp.toDp() },
            ink.accent(Tokens.Emphasis.Accent.secondary),
        )
    }
}

/**
 * A row that opens its menu of choices (`field`), its current one in the accent at the right; the choices open in a
 * ChoicesPanel beside its value while `menu` is this one (iOS: SettingsView.settingMenu).
 */
@Composable
internal fun <T> MenuRow(
    title: String,
    field: Menu,
    menu: Menu?,
    setMenu: (Menu?) -> Unit,
    choices: List<T>,
    current: T,
    name: (T) -> String,
    taps: Taps,
    area: IntRect,
    modifier: Modifier,
    caption: String? = null,
    choose: (T) -> Unit,
) {
    var label by remember { mutableStateOf(IntRect.Zero) }
    val value = name(current)
    // as its choices close (a choice, Back, a tap outside), TalkBack's focus comes back to the row (iOS: dismissMenu),
    // once the panel's window has gone
    val rowFocus = remember { FocusRequester() }
    var shownMenu by remember { mutableStateOf(menu) }
    LaunchedEffect(menu) {
        if (shownMenu == field && menu == null && taps == Taps.TAKEN) {
            withFrameNanos {}
            rowFocus.requestFocus()
        }
        shownMenu = menu
    }
    SettingRow(
        modifier
            .focusRequester(rowFocus)
            .then(if (taps == Taps.TAKEN) Modifier.clickable(role = Role.DropdownList) { setMenu(field) } else Modifier)
            .clearAndSetSemantics {
                contentDescription = title
                stateDescription = value
                role = Role.DropdownList
                onClick { setMenu(field); true }
            },
        onLabelBounds = { label = it },
    ) {
        Titled(title, caption, Modifier.weight(1f))
        Gap()
        SettingValue(value)
        if (menu == field) {
            ChoicesPanel(title, choices, selection = current, name, ChoicePlacement(label, area), close = { setMenu(null) }) {
                setMenu(null)
                choose(it)
            }
        }
    }
}

/** A row with a switch drawn in the ink (InkSwitch). The whole row toggles it; TalkBack reads it as a switch. */
@Composable
internal fun SwitchRow(
    title: String,
    on: Boolean,
    taps: Taps,
    modifier: Modifier,
    caption: String? = null,
    enabled: Boolean = true,
    toggle: (Boolean) -> Unit,
) {
    SettingRow(
        modifier.then(
            if (taps == Taps.TAKEN) Modifier.toggleable(on, enabled, Role.Switch, onValueChange = toggle) else Modifier,
        ),
        spacing = 12.dp,
    ) {
        Titled(title, caption, Modifier.weight(1f))
        Gap()
        InkSwitch(on, enabled)
    }
}
