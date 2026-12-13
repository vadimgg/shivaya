package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.Tokens
import kotlinx.coroutines.launch

/**
 * How every control looks while pressed, as iOS's `.buttonStyle(.plain)`: no decoration, only its label dimmed while a
 * finger is on it. RootScreen provides it as the screens' LocalIndication, so each `clickable` and `toggleable` draws it
 * (with foundation alone, Compose's default is a debug look: a dark box over the control).
 */
internal object PlainButton : IndicationNodeFactory {
    /**
     * A pressed label's opacity: iOS's plain buttons keep about three quarters of their brightness while pressed
     * (measured in the Simulator on the start screen's Settings link), the nearest step being the soft text's.
     */
    const val PRESSED = Tokens.Emphasis.Text.soft

    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = System.identityHashCode(this)

    /** Whether a finger is on the control. */
    private enum class Touch { UP, DOWN }

    private class Node(private val interactions: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private var touch = Touch.UP
        private val dimmed = Paint().apply { alpha = PRESSED.toFloat() }

        override fun onAttach() {
            coroutineScope.launch {
                val presses = mutableSetOf<PressInteraction.Press>()
                interactions.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> presses += interaction
                        is PressInteraction.Release -> presses -= interaction.press
                        is PressInteraction.Cancel -> presses -= interaction.press
                    }
                    val now = if (presses.isEmpty()) Touch.UP else Touch.DOWN
                    if (now != touch) {
                        touch = now
                        invalidateDraw()
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            if (touch == Touch.UP) return drawContent()
            // the layer reaches past the control, so a glow drawn beyond it (CircleOfLight's) dims with it, uncut
            val reach = maxOf(size.maxDimension, 64.dp.toPx())
            val canvas = drawContext.canvas
            canvas.saveLayer(Rect(-reach, -reach, size.width + reach, size.height + reach), dimmed)
            drawContent()
            canvas.restore()
        }
    }
}
