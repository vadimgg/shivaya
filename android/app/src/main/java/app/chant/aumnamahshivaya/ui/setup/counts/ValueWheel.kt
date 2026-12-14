package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.easeOut
import app.chant.aumnamahshivaya.animation.spring
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.CountNumeral
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.ReelSwipe
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import app.chant.aumnamahshivaya.ui.components.reelDrag
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A value chosen by swiping: the chosen one large in the middle, its neighbours small and faint beside it, following
 * the finger and settling on the nearest; a tap on a neighbour chooses it, and a tap on the chosen one asks for more
 * (`onTapChosen`: the count panel). `lit`: a landing's light passing through the chosen one, read as it is drawn. It reports where the
 * chosen one stands (`onChosenBounds`, in the root's coordinates; iOS: ChosenValueBounds), so the panel can take it over
 * in place.
 */
@Composable
internal fun <Value> ValueWheel(
    values: List<Value>,
    selection: Value,
    select: (Value) -> Unit,
    accessibilityName: String,
    label: (Value) -> String,
    modifier: Modifier = Modifier,
    lit: () -> Lit = { Lit() },
    focus: ValueWheel.Focus = ValueWheel.Focus.WHEEL,
    enabled: Boolean = true,
    onTapChosen: () -> Unit = {},
    onChosenBounds: (Rect) -> Unit = {},
) {
    val index = values.indexOf(selection).coerceAtLeast(0)
    val currentIndex by rememberUpdatedState(index)
    val currentValues by rememberUpdatedState(values)
    val currentSelect by rememberUpdatedState(select)
    val currentTapChosen by rememberUpdatedState(onTapChosen)
    /** Where the wheel stands, in places: the chosen value at rest, under the finger while it turns, gliding between. */
    val position = remember { Animatable(index.toFloat()) }
    val swipe = remember { mutableStateOf<ReelSwipe?>(null) }
    val scope = rememberCoroutineScope()
    val glide = spring<Float>(Tokens.Motion.Setup.wheelGlide, Tokens.Motion.Setup.wheelBounce)

    fun choose(i: Int) {
        val chosen = i.coerceIn(0, currentValues.lastIndex)
        scope.launch { position.animateTo(chosen.toFloat(), glide) }
        currentSelect(currentValues[chosen])
    }
    // chosen elsewhere (the count panel): it glides there
    LaunchedEffect(index) {
        if (swipe.value == null) position.animateTo(index.toFloat(), glide)
    }
    // the chosen one shows nothing at once while the panel has it; its neighbours fade
    val neighbours by animateFloatAsState(
        if (focus == ValueWheel.Focus.WHEEL) 1f else 0f, easeOut(Tokens.Motion.Setup.wheelFocus), label = "wheelFocus",
    )

    Box(
        modifier
            .fillMaxWidth()
            .height(Tokens.Layout.Setup.wheelHeight.dp)
            .then(
                if (enabled) Modifier.reelDrag(
                    Reel.wheel, swipe, minimumDistance = 6.dp, orientation = Orientation.Horizontal,
                    start = { position.value.toDouble() },
                    moved = { scope.launch { position.snapTo(it.toFloat()) } },
                    ended = { carried ->
                        swipe.value = null
                        // at most 3 places a fling
                        choose(carried.roundToInt().coerceIn(currentIndex - 3, currentIndex + 3))
                    },
                ) else Modifier,
            )
            .outsetVertically(GLOW_ROOM)
            .fadingSideways()
            // adjustable, as iOS's (VoiceOver's swipe up and down): a slider over its places, TalkBack's adjust gestures and
            // the volume keys stepping it, read by its value's own words
            .clearAndSetSemantics {
                if (!enabled) return@clearAndSetSemantics
                contentDescription = accessibilityName
                stateDescription = label(values[index])
                progressBarRangeInfo = ProgressBarRangeInfo(
                    index.toFloat(), 0f..values.lastIndex.toFloat(), steps = (values.size - 2).coerceAtLeast(0),
                )
                setProgress { choose(it.roundToInt()); true }
                customActions = listOf(CustomAccessibilityAction("Edit the counts") { currentTapChosen(); true })
            },
        contentAlignment = Alignment.Center,
    ) {
        values.forEachIndexed { i, value ->
            val offset = i - position.value.toDouble()             // places from the middle
            if (abs(offset) > 1.7) return@forEachIndexed
            val near = 1 - minOf(abs(offset), 1.0)                  // the chosen one takes the light
            val chosen = i == index
            val shown = if (chosen) (if (focus == ValueWheel.Focus.WHEEL) 1f else 0f) else neighbours
            CountNumeral(
                label(value),
                Modifier
                    .then(if (chosen) Modifier.onGloballyPositioned { onChosenBounds(it.boundsInRoot()) } else Modifier)
                    .graphicsLayer {
                        val scale = Reel.wheel.scale(offset).toFloat()
                        scaleX = scale
                        scaleY = scale
                        alpha = shown * Reel.wheel.opacity(offset).toFloat()
                        translationX = Reel.wheel.position(offset).dp.toPx()
                    }
                    .then(
                        if (enabled) Modifier.onTapGesture {
                            if (i == currentIndex) currentTapChosen() else choose(i)
                        } else Modifier,
                    ),
                lit = lit,
                near = { near },
            )
        }
    }
}

internal object ValueWheel {
    /**
     * Where the chosen value is shown: in the wheel, or handed over to a panel drawn in its place, when the wheel shows
     * nothing (the chosen one at once, so the hand-over can't be seen; its neighbours fading).
     */
    enum class Focus { WHEEL, PANEL }
}

/** Room for the glow above and below, inside the faded edges (iOS: 60 pt). */
private val GLOW_ROOM = 60.dp

/** Lays the content out `by` taller above and below than the space it takes (iOS: a negative padding). */
private fun Modifier.outsetVertically(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = (2 * by.toPx()).roundToInt()
    val placeable = measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + extra, maxHeight = constraints.maxHeight + extra),
    )
    layout(placeable.width, placeable.height - extra) { placeable.place(0, -extra / 2) }
}

/** The values fade out toward either side (iOS: its horizontal mask). */
private fun Modifier.fadingSideways(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, 1 / 3f to Color.Black, 2 / 3f to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }
