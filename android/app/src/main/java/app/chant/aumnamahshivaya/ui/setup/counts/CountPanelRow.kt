package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusable
import app.chant.aumnamahshivaya.ui.components.Reel
import app.chant.aumnamahshivaya.ui.components.dissolve
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.ui.components.CountNumeral
import app.chant.aumnamahshivaya.ui.components.onTapGesture
import app.chant.aumnamahshivaya.ui.components.position
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A count `offset` places from the middle of the reel (read as it is drawn; `rest` places, from the chosen count, at
 * rest): large there (on dials while setting one), smaller and fainter the farther it is, out of sight while a new count
 * is set. Taken off the list (`offset` and `rest` null), it dissolves where it stood; added, it gathers in place
 * (`entering`).
 */
@Composable
internal fun PanelRow(
    choice: Target,
    offset: () -> Double?,
    rest: Int?,
    chosen: Boolean,
    draft: CountDraft?,
    fold: Fold,
    swiping: Swiping,
    entering: Boolean,
    unit: String,
    center: () -> Offset,
    /** Where TalkBack's focus is moved to it, for the chosen count. */
    focus: FocusRequester?,
    onTap: () -> Unit,
    setDial: (Int, Int) -> Unit,
    onGone: () -> Unit,
) {
    val currentTap by rememberUpdatedState(onTap)
    // where it stands: following the finger, or gliding to its place, from where the finger left it
    val glided = remember { Animatable((rest ?: 0).toFloat()) }
    val turned = remember { TurnedPlace() }
    LaunchedEffect(rest, swiping) {
        if (rest == null || swiping == Swiping.TURNING) return@LaunchedEffect
        turned.place?.let { glided.snapTo(it.toFloat()) }
        turned.place = null
        glided.animateTo(rest.toFloat(), Reel.glide())
    }
    /** Where it stands now (places from the middle), read as it is drawn. */
    fun at(): Double {
        val underFinger = if (swiping == Swiping.TURNING) offset() else null
        if (underFinger != null) turned.place = underFinger
        return underFinger ?: glided.value.toDouble()
    }
    val unfolding = fold == Fold.UNFOLDED
    // how far out it stands, for when it unfolds (composed again only as that changes)
    val currentAt by rememberUpdatedState(::at)
    val order by remember { derivedStateOf { abs(currentAt()).roundToInt() } }
    val travel by animateFloatAsState(if (unfolding) 1f else 0f, CountPanelMotion.row(order, unfolding), label = "travel")
    val setting by animateFloatAsState(if (draft != null) 1f else 0f, CountPanelMotion.dials(), label = "setting")
    val dials by animateFloatAsState(if (chosen && draft != null) 1f else 0f, CountPanelMotion.dials(), label = "dials")
    // its dials while it is being set, and those it last showed while they fade
    val setDraft = draft.takeIf { chosen }
    var lastDraft by remember { mutableStateOf<CountDraft?>(null) }
    LaunchedEffect(setDraft) { if (setDraft != null) lastDraft = setDraft }
    // taken off (1) or in place (0)
    val presence = remember { Animatable(if (entering) 1f else 0f) }
    // off the list it has no place at rest (`offset` is a function, never null itself): left in place, a count changed
    // or taken off stayed drawn over the one put in its place, "11" changed to "1" showing as "111"
    val gone = rest == null
    LaunchedEffect(gone) {
        presence.animateTo(if (gone) 1f else 0f, Reel.glide())
        if (gone) onGone()
    }

    val others = unfolding && draft == null
    val takesTaps = !gone && (chosen || others)
    // Keep both views while they cross-fade, but read intermediate opacity only in their drawing layers.
    val numberVisible by remember { derivedStateOf { dials < 1 } }
    val dialsVisible by remember { derivedStateOf { dials > 0 } }
    val shownDials = (setDraft ?: lastDraft).takeIf { dialsVisible }
    Box(
        Modifier
            .position(center)
            .graphicsLayer {
                val at = at()
                val scale = Reel.panel.scale(at).toFloat()
                scaleX = scale
                scaleY = scale
                // the others show as the reel does once unfolded, and not while a count is set on dials
                val alone = if (chosen) 1f else 0f
                val shown = travel * (1 - setting)
                alpha = (alone + (Reel.panel.opacity(at).toFloat() - alone) * shown).coerceIn(0f, 1f)
                translationY = (Reel.panel.position(at) * travel).dp.toPx()
            }
            .dissolve({ presence.value.coerceIn(0f, 1f) }, rise = 0f, spread = 0.12f, blur = 6f)
            .then(if (focus != null) Modifier.focusRequester(focus).focusable() else Modifier)
            .then(
                if (takesTaps) Modifier.onTapGesture { currentTap() } else Modifier,
            )
            // a count that can't be seen or used (the others while dials are up or folded, one dissolving) leaves TalkBack
            .then(
                if (shownDials != null && chosen) Modifier
                else if (!takesTaps && !chosen) Modifier.clearAndSetSemantics {}
                else Modifier.clearAndSetSemantics {
                    contentDescription = if (chosen) "${choice.text} $unit, chosen" else choice.text
                    role = Role.Button
                    val hint = when {
                        !chosen -> "Chooses it"
                        choice == Target.Loop -> "Closes the counts"
                        else -> "Changes it"
                    }
                    if (takesTaps) onClick(hint) { currentTap(); true }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (numberVisible) CountNumeral(choice.text, Modifier.graphicsLayer { alpha = 1 - dials })
        if (shownDials != null) DigitDials(shownDials, setDial, Modifier.graphicsLayer { alpha = dials })
    }
}

/**
 * Where a count last stood under the finger, written as it is drawn while the reel turns, for its glide to start from
 * as the finger lets go; not observed, as nothing is drawn from it.
 */
private class TurnedPlace {
    var place: Double? = null
}
