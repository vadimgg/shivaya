package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.crossfade
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.TextStyle
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.inkTracking
import app.chant.aumnamahshivaya.ui.components.Glow
import app.chant.aumnamahshivaya.ui.components.GlowingText
import app.chant.aumnamahshivaya.ui.components.Lit
import app.chant.aumnamahshivaya.ui.components.LitText
import app.chant.aumnamahshivaya.ui.components.NumericText
import app.chant.aumnamahshivaya.ui.components.WordButton
import app.chant.aumnamahshivaya.ui.components.WordDot
import app.chant.aumnamahshivaya.ui.components.choiceEmphasis
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.settingsAway
import app.chant.aumnamahshivaya.ui.setup.counts.ValueWheel

// The start screen's controls, for either chant: how long to chant (CountChoice) and Begin (BeginButton). Each can be
// lit by the light passing over the screen (`Lit`: Aum's landing drops, Shiva's gusts, the changing wave), and each
// takes the start screen's tones from LocalInk as they ease from one chant's to the other's.

/**
 * The chosen count (rounds, minutes, or continuous playback), what it comes to (`estimate`), and the measures to
 * switch between. A tap on the chosen count opens the count panel (`openCounts`), which then shows it (`focus`); the
 * wheel reports where it stands (`onChosenBounds`). The light over the count (`number`) and the words beneath
 * (`words`) is read as it is drawn, so light passing composes them only as it comes and goes.
 */
@Composable
internal fun CountChoice(
    plan: SessionPlan,
    controls: ChantControls,
    estimate: String,
    number: () -> Lit = { Lit() },
    words: () -> Lit = { Lit() },
    focus: ValueWheel.Focus = ValueWheel.Focus.WHEEL,
    enabled: Boolean = true,
    openCounts: () -> Unit = {},
    onChosenBounds: (Rect) -> Unit = {},
) {
    val unit = plan.measure.word.replaceFirstChar { it.uppercase() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // the old and new wheels overlap as they cross
        AnimatedContent(
            targetState = plan,
            transitionSpec = {
                crossfade(easeInOut(Tokens.Motion.Setup.measure)) using SizeTransform(clip = false)
            },
            contentKey = { it.measure to it.chant },
            label = "wheel",
        ) { shown ->
            ValueWheel(
                shown.choices, shown.target, controls::selectTarget, accessibilityName = unit, label = { it.text },
                lit = number, focus = focus, enabled = enabled, onTapChosen = openCounts, onChosenBounds = onChosenBounds,
            )
        }
        // the words beneath give way while the count panel has the count (its own heading says what it comes to)
        Column(
            Modifier.settingsAway(
                if (focus == ValueWheel.Focus.PANEL) SettingsMotion.Way.GOING else SettingsMotion.Way.COMING, fromButton = 1,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Estimate(estimate, words)
            Measures(plan, controls, words, unit, enabled)
        }
    }
}

/** What the count comes to, beneath the wheel, brightening and warming in the light passing (iOS: a shadow, radius 7). */
@Composable
private fun Estimate(text: String, lit: () -> Lit) {
    val ink = LocalInk.current
    PlanText(text, Tokens.Typography.soft, lit, strength = 0.3, radius = 7.0) {
        // its figures roll as the wheel turns, on the wheel's spring (iOS: numericText, in the selection's animation)
        NumericText(
            text, Tokens.Typography.soft, { ink.light(Tokens.Emphasis.Text.quiet + 0.2 * lit().glow) },
            NumericText.Pace.Spring(Tokens.Motion.Setup.wheelGlide, Tokens.Motion.Setup.wheelBounce),
        )
    }
}

/** The measures to switch between (ROUNDS · MINUTES), or the only one Settings' Length leaves. */
@Composable
private fun Measures(plan: SessionPlan, controls: ChantControls, lit: () -> Lit, unit: String, enabled: Boolean) {
    val modifier = Modifier.padding(top = Tokens.Layout.Setup.measuresTop.dp)
    if (plan.lengthOptions != LengthOptions.ROUNDS_OR_MINUTES) {
        MeasureWord(unit.uppercase(), Tokens.Emphasis.Accent.strong, lit, modifier)
        return
    }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(Tokens.Layout.Setup.measureSpacing.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // each side has the width of the wider word, so the dot stays centred
        Box(contentAlignment = Alignment.CenterEnd) {
            MeasureWidth()
            MeasureButton(Measure.ROUNDS, plan, controls, lit, enabled)
        }
        WordDot { Tokens.Emphasis.faint + 0.4 * lit().glow }
        Box(contentAlignment = Alignment.CenterStart) {
            MeasureWidth()
            MeasureButton(Measure.MINUTES, plan, controls, lit, enabled)
        }
    }
}

/** A measure to switch to, brighter when it is the one chosen. */
@Composable
private fun MeasureButton(
    measure: Measure, plan: SessionPlan, controls: ChantControls, lit: () -> Lit, enabled: Boolean,
) {
    val selected = plan.measure == measure
    val emphasis = animateFloatAsState(
        choiceEmphasis(selected).toFloat(), easeInOut(Tokens.Motion.Setup.measure), label = "measure",
    )
    PlanText(measure.word.uppercase(), Tokens.Typography.words, lit, 0.25, 6.0, textModifier = measurePadding) {
        WordButton(
            measure.word.uppercase(), onClick = { controls.selectMeasure(measure) }, Modifier.semantics { this.selected = selected },
            emphasis = { emphasis.value + 0.15 * lit().glow },
            enabled = enabled,
            vertical = Tokens.Layout.Setup.measureVertical,
            horizontal = Tokens.Layout.Setup.measureHorizontal,
        )
    }
}

/** A measure's word as it stands when it is the only one: not a button. */
@Composable
private fun MeasureWord(title: String, emphasis: Double, lit: () -> Lit, modifier: Modifier) {
    PlanText(title, Tokens.Typography.words, lit, 0.25, 6.0, modifier, textModifier = measurePadding) {
        val ink = LocalInk.current
        InkText(title, Tokens.Typography.words, { ink.accent(emphasis + 0.15 * lit().glow) }, measurePadding)
    }
}

/**
 * `text` in the light passing over the controls (`lit`): its glow beneath (`strength` and `radius`), `content` as the
 * lettering, the band of light over it; `textModifier` pads the glow and the band as the lettering is.
 */
@Composable
private inline fun PlanText(
    text: String,
    style: TextStyle,
    noinline lit: () -> Lit,
    strength: Double,
    radius: Double,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = LitText(
    text, style, { lit().pass }, modifier, bandModifier = textModifier,
    glow = { PlanGlow(text, style, lit, strength, radius, textModifier) }, content = content,
)

/** A soft shadow laid out with the word, so the wave changes its brightness in the draw phase. */
@Composable
private fun PlanGlow(
    text: String,
    style: TextStyle,
    lit: () -> Lit,
    strength: Double,
    radius: Double,
    modifier: Modifier = Modifier,
) {
    val ink = LocalInk.current
    GlowingText(
        text, Ink.style(style).copy(color = Color.Transparent, textAlign = TextAlign.Center),
        { ink.accent(strength * lit().glow) }, radius = { radius },
        modifier.inkTracking(style).clearAndSetSemantics {}.graphicsLayer { alpha = if (lit().glow > 0) 1f else 0f },
        drawing = Glow.STAND_IN,
    )
}

/** The wider word's width, unseen. */
@Composable
private fun MeasureWidth() {
    InkText(Measure.MINUTES.word.uppercase(), Tokens.Typography.words, Color.Transparent, measurePadding.clearAndSetSemantics {})
}

private val measurePadding = Modifier.padding(vertical = Tokens.Layout.Setup.measureVertical.dp, horizontal = Tokens.Layout.Setup.measureHorizontal.dp)
