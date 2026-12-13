package app.chant.aumnamahshivaya.ui.components

import androidx.compose.ui.text.TextLayoutResult

/**
 * Text as BasicText laid it out (its `onTextLayout`), for drawing it again in the draw phase in another light: the
 * layout always comes before the drawing it serves, so it needn't be observed.
 */
internal class LaidOutText {
    var layout: TextLayoutResult? = null
}
