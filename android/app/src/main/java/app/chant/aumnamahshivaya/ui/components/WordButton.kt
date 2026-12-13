package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens

/**
 * A word that acts, as iOS's WordButton and its measure words (ROUNDS · MINUTES): carved capitals in the accent, no
 * outline. A plain action shows at the normal brightness; a choice, brighter when chosen (`choiceEmphasis`); disabled,
 * faint. Its padding is iOS's WordButton's (the session's choices, the count panel's actions) unless the place sets its
 * own (the measure words). `description` is what TalkBack reads in place of the word, when it says more ("Remove 108").
 */
@Composable
internal fun WordButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: Double = Tokens.Emphasis.Accent.normal,
    enabled: Boolean = true,
    description: String? = null,
    vertical: Double = Tokens.Layout.Session.wordButtonVertical,
    horizontal: Double = Tokens.Layout.Session.wordButtonHorizontal,
) = WordButton(title, onClick, modifier, { emphasis }, enabled, description, vertical, horizontal)

/** A WordButton whose brightness is read as it is drawn (a measure word in the light passing). */
@Composable
internal fun WordButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: () -> Double,
    enabled: Boolean = true,
    description: String? = null,
    vertical: Double = Tokens.Layout.Session.wordButtonVertical,
    horizontal: Double = Tokens.Layout.Session.wordButtonHorizontal,
) {
    val ink = LocalInk.current
    InkText(
        title, Tokens.Typography.words, { ink.accent(if (enabled) emphasis() else Tokens.Emphasis.faint) },
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.clearAndSetSemantics { contentDescription = description } else Modifier)
            .padding(vertical = vertical.dp, horizontal = horizontal.dp),
    )
}

/** A choice's brightness, as iOS's measure words: strong when it is the one chosen, quiet otherwise. */
internal fun choiceEmphasis(chosen: Boolean): Double =
    if (chosen) Tokens.Emphasis.Accent.strong else Tokens.Emphasis.Setup.measureOther

/** The small dot between two words (iOS: the measures', the count panel's and the session's divider), 2.5 dp as iOS's. */
@Composable
internal fun WordDot(emphasis: Double = Tokens.Emphasis.faint) = WordDot { emphasis }

/** The dot between two words, its brightness read as it is drawn (the measures' in the light passing). */
@Composable
internal fun WordDot(emphasis: () -> Double) {
    val ink = LocalInk.current
    // as Modifier.background draws its shape
    Box(
        Modifier.size(2.5.dp).clearAndSetSemantics {}.drawBehind {
            drawOutline(CircleShape.createOutline(size, layoutDirection, this), ink.accent(emphasis()))
        },
    )
}
