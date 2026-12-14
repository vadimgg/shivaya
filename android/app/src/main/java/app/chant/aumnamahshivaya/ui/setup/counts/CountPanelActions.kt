package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.ui.components.WordButton
import app.chant.aumnamahshivaya.ui.components.WordDot
import app.chant.aumnamahshivaya.ui.components.position

/**
 * The panel's two actions, one quiet line of carved capitals above the footer: remove the chosen count and add one; on
 * the dials, cancel and add (or save a change).
 */
@Composable
internal fun Actions(
    plan: SessionPlan,
    draft: CountDraft?,
    fold: Fold,
    center: () -> Offset,
    footerTop: Dp,
    back: () -> Unit,
    startAdding: () -> Unit,
    confirmSetting: () -> Unit,
    remove: () -> Unit,
) {
    val removing = draft == null
    val saving = draft != null && draft.purpose != CountDraft.Purpose.Adding
    val showing = fold == Fold.UNFOLDED
    val shown by animateFloatAsState(if (showing) 1f else 0f, CountPanelMotion.buttons(showing), label = "actions")
    val y = with(LocalDensity.current) { (footerTop - Tokens.Layout.CountPanel.actionsAbove.dp).toPx() }
    Row(
        Modifier
            .position { Offset(center().x, y) }
            .graphicsLayer { alpha = shown }
            .then(if (showing) Modifier else Modifier.clearAndSetSemantics {}.withholdingTaps()),
        horizontalArrangement = Arrangement.spacedBy(Tokens.Layout.CountPanel.actionSpacing.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WordButton(
            if (removing) "REMOVE" else "CANCEL", onClick = if (removing) remove else back,
            enabled = !removing || plan.canRemoveChoice,
            description = if (removing) "Remove ${plan.target.text}" else "Cancel",
        )
        WordDot()
        WordButton(
            if (saving) "SAVE" else "ADD", onClick = if (removing) startAdding else confirmSetting,
            enabled = draft == null || draft.value in plan.measure.range,
            description = draft?.let { if (saving) "Save ${it.value}" else "Add ${it.value}" } ?: "Add a count",
        )
    }
}

/** Takes the touches before the content can (while the actions are going). */
private fun Modifier.withholdingTaps(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}
