package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle as ComposeTextStyle

/**
 * Text as BasicText laid it out (its `onTextLayout`), for drawing it again in the draw phase in another light: the
 * layout always comes before the drawing it serves, so it needn't be observed.
 */
internal class LaidOutText {
    var layout: TextLayoutResult? = null
}

/**
 * `text` laid out in `style` and drawn by `draw` alone (BasicText's own drawing is left out), in the draw phase, so
 * what it draws can follow the light of each frame without the text being composed again; nothing is drawn before the
 * text has its layout. `laidOut` keeps the layout, for another copy of the text drawn with it.
 */
@Composable
internal fun DrawnText(
    text: String,
    style: ComposeTextStyle,
    modifier: Modifier = Modifier,
    laidOut: LaidOutText = remember { LaidOutText() },
    draw: DrawScope.(TextLayoutResult) -> Unit,
) {
    BasicText(
        text,
        modifier.drawWithContent {
            val layout = laidOut.layout ?: return@drawWithContent
            draw(layout)
        },
        style, onTextLayout = { laidOut.layout = it },
    )
}
