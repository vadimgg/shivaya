package app.chant.aumnamahshivaya.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Tokens

/**
 * An overlay's name in the place of the chant's: Settings, the count panel's measure (iOS: ScreenTitle). Carved
 * capitals in the light tone, a heading for TalkBack.
 */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    InkText(text, Tokens.Typography.screenTitle, LocalInk.current.light, modifier.semantics { heading() })
}
