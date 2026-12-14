package app.chant.aumnamahshivaya.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Fades the content out where `mask` is transparent, as iOS's `.mask` with a gradient: the content is composited
 * offscreen and the mask's brush (made as it is drawn, so it can follow the size) kept over it (BlendMode.DstIn).
 */
internal fun Modifier.fadingMask(mask: DrawScope.() -> Brush): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(mask(), blendMode = BlendMode.DstIn)
        }
