package app.chant.aumnamahshivaya.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.Tokens
// TODO: [arch] A shared component reaching up into a screen's package: NumberDial takes Reel, ReelSwipe, reelDrag and
//  CountPanelMotion.glide from ui/setup (Lit and LightBand: see CountNumeral.kt). Move Reel.kt into ui/components, with
//  the glide it needs (iOS's Reel.swift into UI/Components with it), so components depend on nothing above them.
import app.chant.aumnamahshivaya.ui.setup.CountPanelMotion
import app.chant.aumnamahshivaya.ui.setup.Reel
import app.chant.aumnamahshivaya.ui.setup.ReelSwipe
import app.chant.aumnamahshivaya.ui.setup.reelDrag
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** How a NumberDial's value shows, and when it reports a new one. */
internal object NumberDial {
    /** As it is, or faint (a zero leading a count). */
    enum class Emphasis { STANDARD, LEADING_ZERO }

    /** As each value passes the middle under the finger, or once the reel has settled. */
    enum class Update { WHILE_TURNING, WHEN_SETTLED }
}

/**
 * A vertical reel that wraps through a range of numbers (iOS: NumberDial). Drag it (up for larger), tap a neighbour,
 * or adjust it with TalkBack's swipes up and down. `set` is told each new value, as `update` says.
 */
@Composable
internal fun NumberDial(
    value: Int,
    range: IntRange,
    label: String,
    modifier: Modifier = Modifier,
    emphasis: NumberDial.Emphasis = NumberDial.Emphasis.STANDARD,
    update: NumberDial.Update = NumberDial.Update.WHEN_SETTLED,
    format: (Int) -> String = { "$it" },
    set: (Int) -> Unit,
) {
    val currentValue by rememberUpdatedState(value)
    val currentSet by rememberUpdatedState(set)
    val count = range.last - range.first + 1
    fun wrapped(slot: Int): Int = range.first + Math.floorMod(slot, count)

    /** Where the reel stands, counting whole turns (so 9 → 0 rolls on rather than back): the range wraps around it. */
    val turn = remember { Animatable((value - range.first).toFloat()) }
    val swipe = remember { mutableStateOf<ReelSwipe?>(null) }
    val scope = rememberCoroutineScope()

    fun select(nearTo: Double) {
        val next = wrapped(nearTo.roundToInt())
        if (next != currentValue) currentSet(next)
    }

    fun step(to: Double) {
        scope.launch { turn.animateTo(to.toFloat(), CountPanelMotion.glide()) }
        select(to)
    }

    // settled, it follows a value set from elsewhere (one restored after a failed edit)
    LaunchedEffect(value) {
        if (update != NumberDial.Update.WHEN_SETTLED || swipe.value != null) return@LaunchedEffect
        if (wrapped(turn.targetValue.roundToInt()) != value) turn.snapTo((value - range.first).toFloat())
    }

    // a light tick as its value changes
    SensoryFeedback(value, Feedback.SELECTION)

    // where it stands is read as it is drawn: a frame of a drag or glide composes the dial again only as a new count
    // reaches its slots
    val base by remember { derivedStateOf { floor(turn.value).toInt() } }
    Box(
        modifier
            .height((2 * reel.nearGap + 70).dp)                // the faint digits within reach of a swipe or a tap
            .reelDrag(
                reel, swipe, minimumDistance = 4.dp,
                start = { turn.value.toDouble() },
                moved = {
                    scope.launch { turn.snapTo(it.toFloat()) }
                    if (update == NumberDial.Update.WHILE_TURNING) select(it)
                },
                ended = { carried ->
                    swipe.value = null
                    step(Math.round(carried).toDouble())
                },
            )
            // adjustable, as iOS's accessibilityAdjustableAction: TalkBack's swipe up or down steps it
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = format(value)
                progressBarRangeInfo = ProgressBarRangeInfo((value - range.first).toFloat(), 0f..(count - 1f), steps = count - 2)
                setProgress { target ->
                    val at = Math.round(turn.targetValue).toInt()
                    step((at + target.roundToInt() - Math.floorMod(at, count)).toDouble())
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        for (slot in base - 2..base + 3) {
            CountNumeral(
                format(wrapped(slot)),
                Modifier
                    .graphicsLayer {
                        val offset = slot - turn.value.toDouble()
                        val faint = emphasis == NumberDial.Emphasis.LEADING_ZERO && abs(offset) < 0.5
                        val scale = reel.scale(offset).toFloat()
                        scaleX = scale
                        scaleY = scale
                        alpha = (reel.opacity(offset) * if (faint) leadingZero else 1.0).toFloat()
                        translationY = reel.position(offset).dp.toPx()
                    }
                    .onTapGesture { if (abs(slot - turn.value) > 0.5) step(slot.toDouble()) },
                near = { maxOf(1 - abs(slot - turn.value.toDouble()), 0.0) },
            )
        }
    }
}

private val reel = Reel(Tokens.Layout.CountPanel.dialReel)

/** A zero leading a count shows faint. */
private const val leadingZero = Tokens.Emphasis.faint
