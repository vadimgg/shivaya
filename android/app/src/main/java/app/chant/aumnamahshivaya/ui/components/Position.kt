package app.chant.aumnamahshivaya.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/**
 * Places the content with its centre at `center` (px, from the parent's top left), as SwiftUI's `.position`: it takes
 * the whole space, so the content's own size doesn't move it. `center` is read as it is placed.
 */
internal fun Modifier.position(center: () -> Offset): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val c = center()
        placeable.place((c.x - placeable.width / 2f).roundToInt(), (c.y - placeable.height / 2f).roundToInt())
    }
}
