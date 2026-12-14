package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.MIN_TAP

/**
 * A menu's choices, opening over its row where `placement` says: a small near-black panel with a hairline outline, one
 * choice per line, the chosen one brighter in the accent, scrolling if the room that way is too short (iOS:
 * ChoicesPanel). A choice, a tap outside, or Back closes it; TalkBack names it by `title`.
 */
@Composable
internal fun <T> ChoicesPanel(
    title: String,
    choices: List<T>,
    selection: T,
    name: (T) -> String,
    placement: ChoicePlacement,
    close: () -> Unit,
    choose: (T) -> Unit,
) {
    val ink = LocalInk.current
    val density = LocalDensity.current
    Popup(placement, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        // in the screen's own density, which the popup's window doesn't carry by itself (DesignScale, ReadingSize)
        CompositionLocalProvider(LocalDensity provides density) {
            // as it opens, TalkBack's focus moves to the chosen choice (iOS: `focused = selection` on appearing)
            val chosenFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (selection in choices) chosenFocus.requestFocus() }
            Column(
                Modifier
                    .widthIn(max = with(density) { placement.maxWidth.toDp() })
                    .width(IntrinsicSize.Max)
                    .heightIn(max = with(density) { placement.maxHeight.toDp() })
                    .background(Color.Black, PanelShape)
                    .border(0.6.dp, ink.accent(Tokens.Emphasis.outline), PanelShape)
                    .clip(PanelShape)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
                    .semantics { paneTitle = title },
            ) {
                for (choice in choices) {
                    val chosen = choice == selection
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MIN_TAP)
                            .then(if (chosen) Modifier.focusRequester(chosenFocus) else Modifier)
                            .clickable(role = Role.Button) { choose(choice) }
                            .semantics { selected = chosen }
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        InkText(
                            name(choice), Tokens.Typography.soft,
                            if (chosen) ink.accent(Tokens.Emphasis.Accent.strong)
                            else ink.light.copy(alpha = Tokens.Emphasis.Text.soft.toFloat()),
                            align = TextAlign.Start,
                        )
                    }
                }
            }
        }
    }
}

private val PanelShape = RoundedCornerShape(12.dp)

/**
 * Where a menu's choices open (iOS: SettingsView.choiceOverlay): over the row's label (`row`), their right edge at its
 * right, down from its top when there is as much room below as above in `area`, and otherwise up from its bottom; no
 * wider than the row nor taller than the room that way (window px).
 */
internal class ChoicePlacement(private val row: IntRect, area: IntRect) : PopupPositionProvider {
    /** Which way the choices open from the row. */
    enum class Direction { DOWN, UP }

    private val down = area.bottom - row.top
    private val up = row.bottom - area.top
    val direction = if (down >= up) Direction.DOWN else Direction.UP
    val maxWidth: Int get() = maxOf(1, row.width)
    val maxHeight: Int get() = maxOf(1, if (direction == Direction.DOWN) down else up)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        row.right - popupContentSize.width,
        if (direction == Direction.DOWN) row.top else row.bottom - popupContentSize.height,
    )
}
