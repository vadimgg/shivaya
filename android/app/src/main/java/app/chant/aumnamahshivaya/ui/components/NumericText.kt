package app.chant.aumnamahshivaya.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.roundToInt
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.spring
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.TextStyle

/**
 * Text whose changed characters roll into place, as SwiftUI's `.contentTransition(.numericText())`: each character that
 * changes, its place counted from the end, rises from below as the one it replaces rises out of sight above, both
 * fading, at `pace`; the rest stay. TalkBack reads it whole (`description`, the text itself unless given).
 */
@Composable
internal fun NumericText(
    text: String,
    style: TextStyle,
    color: Color,
    pace: NumericText.Pace,
    modifier: Modifier = Modifier,
    description: String = text,
) = NumericText(text, style, { color }, pace, modifier, description)

/** NumericText, its colour read as it is drawn (the start screen's estimate in the light passing). */
@Composable
internal fun NumericText(
    text: String,
    style: TextStyle,
    color: () -> Color,
    pace: NumericText.Pace,
    modifier: Modifier = Modifier,
    description: String = text,
) {
    // a character in a place the text before didn't have rolls in, unless the text has only just appeared
    var appearance by remember { mutableStateOf(NumericText.Appearance.APPEARING) }
    LaunchedEffect(Unit) { appearance = NumericText.Appearance.APPEARED }
    val composeStyle = Ink.style(style)
    val measurer = rememberTextMeasurer()
    Row(
        modifier
            .clearAndSetSemantics { contentDescription = description }
            .layout { measurable, constraints ->
                // the text's baseline, standing still: left to AnimatedContent, it follows a character rolling out of
                // sight, and keeps its height after, so the text sat half a line off its neighbours' (CountLabel's total)
                val placeable = measurable.measure(constraints)
                val still = measurer.measure(text, composeStyle)
                val baseline = placeable.height - (still.size.height - still.firstBaseline.roundToInt())
                layout(placeable.width, placeable.height, mapOf(FirstBaseline to baseline, LastBaseline to baseline)) {
                    placeable.place(0, 0)
                }
            },
        verticalAlignment = Alignment.Bottom,
    ) {
        text.forEachIndexed { i, c ->
            // each place counted from the end, as a number's figures are: its units stay its units as it grows
            key(text.length - i) {
                var shown by remember { mutableStateOf(if (appearance == NumericText.Appearance.APPEARED) "" else c.toString()) }
                LaunchedEffect(c) { shown = c.toString() }
                AnimatedContent(
                    shown,
                    transitionSpec = {
                        (slideInVertically(pace.spec()) { it / 2 } + fadeIn(pace.spec())) togetherWith
                            (slideOutVertically(pace.spec()) { -it / 2 } + fadeOut(pace.spec())) using
                            SizeTransform(clip = false) { _, _ -> pace.spec() }
                    },
                    contentAlignment = Alignment.BottomCenter,
                    label = "numericText",
                ) { BasicText(it, style = composeStyle, color = { color() }) }
            }
        }
    }
}

internal object NumericText {
    /** Whether the text is appearing (its first composition) or has appeared. */
    enum class Appearance { APPEARING, APPEARED }

    /** How a change moves: eased over a duration, or on a SwiftUI spring (seconds, bounce). */
    sealed interface Pace {
        data class EaseInOut(val duration: Double) : Pace
        data class Spring(val duration: Double, val bounce: Double) : Pace

        fun <T> spec(): FiniteAnimationSpec<T> = when (this) {
            is EaseInOut -> easeInOut(duration)
            is Spring -> spring(duration, bounce)
        }
    }
}
