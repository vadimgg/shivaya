package app.chant.aumnamahshivaya.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import app.chant.aumnamahshivaya.R

/** The shared icons' names (iOS: ChantIcon.Symbol), each a drawing in `shared/icons/drawable/`. */
internal object ChantIcon {
    enum class Symbol(@param:DrawableRes val drawable: Int) {
        SETTINGS(R.drawable.ic_settings),
        CHEVRON_LEFT(R.drawable.ic_chevron_left),
        UNFOLD_MORE(R.drawable.ic_unfold_more),
        PLAY(R.drawable.ic_play),
        PAUSE(R.drawable.ic_pause),
    }
}

/**
 * A shared icon in `tint`, fitted to a square of `size` (iOS: ChantIcon). TalkBack skips it: the enclosing control
 * supplies the label.
 */
@Composable
internal fun ChantIcon(symbol: ChantIcon.Symbol, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Image(painterResource(symbol.drawable), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
