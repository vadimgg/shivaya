package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens

/** The session's running count, its figures rolling as it grows, with a total when the plan has one (iOS: CountLabel). */
@Composable
internal fun CountLabel(count: Int, target: Int?, modifier: Modifier = Modifier, animated: Boolean = true) {
    val ink = LocalInk.current
    val style = Tokens.Typography.smallNumber
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Tokens.Layout.Session.countSpacing.dp)) {
        val color = ink.light.copy(alpha = Tokens.Emphasis.Text.bright.toFloat())
        if (animated) {
            NumericText(
                "$count", style, color, NumericText.Pace.EaseInOut(Tokens.Motion.Session.count), Modifier.alignByBaseline(),
            )
        } else {
            InkText("$count", style, color, Modifier.alignByBaseline())
        }
        if (target != null) {
            InkText(
                "/ $target", style, ink.light.copy(alpha = Tokens.Emphasis.Session.countTotal.toFloat()),
                Modifier.alignByBaseline(),
            )
        }
    }
}
