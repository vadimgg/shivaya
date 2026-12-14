package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantPreferences.LengthOptions
import app.chant.aumnamahshivaya.session.SessionPlan
import app.chant.aumnamahshivaya.session.SessionPlan.Measure
import app.chant.aumnamahshivaya.session.SessionPlan.Target
import app.chant.aumnamahshivaya.theme.Ink
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.TextStyle
import app.chant.aumnamahshivaya.theme.Tokens
import app.chant.aumnamahshivaya.theme.inkTracking
import app.chant.aumnamahshivaya.theme.formatMinutes
import app.chant.aumnamahshivaya.ui.components.CapsuleButtonStyle
import app.chant.aumnamahshivaya.ui.components.Glow
import app.chant.aumnamahshivaya.ui.components.GlowingText
import app.chant.aumnamahshivaya.ui.components.NumericText
import app.chant.aumnamahshivaya.ui.components.capsuleButton
import app.chant.aumnamahshivaya.ui.components.capsuleFace
import app.chant.aumnamahshivaya.ui.components.capsuleGlowFallback
import app.chant.aumnamahshivaya.ui.components.shadowBlur
import app.chant.aumnamahshivaya.ui.components.WordButton
import app.chant.aumnamahshivaya.ui.components.WordDot
import app.chant.aumnamahshivaya.ui.components.choiceEmphasis
import app.chant.aumnamahshivaya.ui.settings.SettingsMotion
import app.chant.aumnamahshivaya.ui.settings.settingsAway
import kotlin.math.pow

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
                fadeIn(easeInOut(Tokens.Motion.Setup.measure)) togetherWith
                    fadeOut(easeInOut(Tokens.Motion.Setup.measure)) using SizeTransform(clip = false)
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

/**
 * What the plan (or `target`, in its measure) comes to in its own chant's recording: about how long, in rounds; about
 * how many rounds, in minutes; or that it plays until stopped.
 */
internal fun estimate(plan: SessionPlan, controls: ChantControls, target: Target = plan.target): String {
    if (target == Target.Loop) return "plays until you stop"
    val limit = controls.limit(plan, target) ?: return ""
    return when (plan.measure) {
        Measure.ROUNDS -> "≈ " + formatMinutes(limit.endTime)
        Measure.MINUTES ->
            "≈ ${limit.count} ${Chant.roundUnit(limit.count)}"
    }
}

/** What the count comes to, beneath the wheel, brightening and warming in the light passing (iOS: a shadow, radius 7). */
@Composable
private fun Estimate(text: String, lit: () -> Lit) {
    val ink = LocalInk.current
    Box(contentAlignment = Alignment.Center) {
        PlanGlow(text, Tokens.Typography.soft, lit, strength = 0.3, radius = 7.0)
        // its figures roll as the wheel turns, on the wheel's spring (iOS: numericText, in the selection's animation)
        NumericText(
            text, Tokens.Typography.soft, { ink.light.copy(alpha = (Tokens.Emphasis.Text.quiet + 0.2 * lit().glow).toFloat()) },
            NumericText.Pace.Spring(Tokens.Motion.Setup.wheelGlide, Tokens.Motion.Setup.wheelBounce),
        )
        LightBand(text, Tokens.Typography.soft, { lit().pass })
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
    Box(contentAlignment = Alignment.Center) {
        PlanGlow(measure.word.uppercase(), Tokens.Typography.words, lit, 0.25, 6.0, measurePadding)
        WordButton(
            measure.word.uppercase(), onClick = { controls.selectMeasure(measure) }, Modifier.semantics { this.selected = selected },
            emphasis = { emphasis.value + 0.15 * lit().glow },
            enabled = enabled,
            vertical = Tokens.Layout.Setup.measureVertical,
            horizontal = Tokens.Layout.Setup.measureHorizontal,
        )
        LightBand(measure.word.uppercase(), Tokens.Typography.words, { lit().pass }, measurePadding)
    }
}

/** A measure's word as it stands when it is the only one: not a button. */
@Composable
private fun MeasureWord(title: String, emphasis: Double, lit: () -> Lit, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        PlanGlow(title, Tokens.Typography.words, lit, 0.25, 6.0, measurePadding)
        val ink = LocalInk.current
        InkText(title, Tokens.Typography.words, { ink.accent(emphasis + 0.15 * lit().glow) }, measurePadding)
        LightBand(title, Tokens.Typography.words, { lit().pass }, measurePadding)
    }
}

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

/**
 * Begin, and its light when a landing's light reaches it: two lights set off round its outline from the top at the
 * pace the light arrived (~320 dp/s), slowing smoothly to rest as they meet at the bottom (1.5 s); as they settle it
 * fills with a faint warm glow and a shine passes across the word; then it settles. Its glow is the button blurred
 * beneath it, as iOS's shadow (Android 12 and later; before, a haze round it: Glow). Its light is read as it is
 * drawn, so light passing composes it only as it comes and goes. Disabled (while the chant changes or loads), its word
 * fades to faint, as iOS's disabled button dims.
 */
@Composable
internal fun BeginButton(lit: () -> Lit, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalInk.current
    val run = { BeginRun(lit().run) }
    fun look(run: BeginRun, strength: Double): CapsuleButtonStyle {
        val tint = if (enabled) Tokens.Emphasis.Accent.strong + 0.1 * run.warm else Tokens.Emphasis.faint
        return CapsuleButtonStyle(
            Tokens.Typography.button, Tokens.Layout.Setup.beginVertical, Tokens.Layout.Setup.beginHorizontal,
            tint = ink.accent(tint * strength), outline = ink.accent((Tokens.Emphasis.outline + 0.2 * run.warm) * strength),
            lineWidth = 0.6 + 0.15 * run.warm, fill = ink.accent(0.09 * run.filled * strength),
        )
    }
    /** Its glow's look: the button at the glow's strength. */
    fun glow(run: BeginRun) = look(run, Tokens.Emphasis.Setup.beginGlow + 0.18 * run.warm + 0.15 * run.filled)
    /** How far its glow spreads (iOS's shadow radius). */
    fun glowRadius(run: BeginRun) = 14 + 6 * run.warm
    // its padding and size, which the light doesn't change
    val shape = look(BeginRun(0.0), 1.0)
    Box(modifier, contentAlignment = Alignment.Center) {
        when (Glow.drawn) {
            Glow.BLURRED -> Box(
                Modifier.matchParentSize().clearAndSetSemantics {}.shadowBlur { glowRadius(run()) }
                    .capsuleFace(shape) { glow(run()) },
                contentAlignment = Alignment.Center,
            ) {
                InkText(BEGIN, Tokens.Typography.button, { glow(run()).tint })
            }
            Glow.STAND_IN -> Box(
                Modifier.matchParentSize().capsuleGlowFallback({ glow(run()).outline }, { glowRadius(run()) }),
            )
        }
        Box(Modifier.capsuleButton(shape, enabled, onClick) { look(run(), 1.0) }, contentAlignment = Alignment.Center) {
            InkText(BEGIN, Tokens.Typography.button, { look(run(), 1.0).tint })
            LightBand(BEGIN, Tokens.Typography.button, { run().shine }, sweep = LightBand.Sweep.ACROSS)
        }
        RingRun({ run().ring }, { run().shown }, Modifier.matchParentSize())
    }
}

/** Begin's run at `u`, the time through it (0 … 1, and on as it settles). */
private class BeginRun(u: Double) {
    /** Where the lights are: quick, easing to rest. */
    val ring = 1 - (1 - u.coerceIn(0.0, 1.0)).pow(2.2)
    val shown = if (u > 0 && u < 1.05) smoothstep(0.0, 0.06, u) * (1 - smoothstep(0.8, 1.05, u)) else 0.0
    val warm = smoothstep(0.0, 0.1, u) * (1 - smoothstep(0.95, 1.7, u))
    val filled = smoothstep(0.5, 0.78, u) * (1 - smoothstep(0.95, 1.65, u))

    /** The shine across the word. */
    val shine = (u - 0.55) / 0.5
}

/** Time through Begin's run (0 … 1): the light arrived at ~320 dp/s (a pass of 0.75 s) and the run takes 1.5 s. */
private val Lit.run: Double get() = pass * 0.75 / 1.5

/**
 * The light as Begin shows it: only its passage, while anything of it shows (its run from 0 until it has settled at
 * 1.7), so light that has gone by compares equal to none and Begin isn't composed again for it.
 */
internal val Lit.onBegin: Lit get() = if (run > 0 && run < 1.7) Lit(pass = pass) else Lit()

/** Begin's word, in capitals as iOS writes it (Cinzel draws lower case as small capitals). */
private const val BEGIN = "BEGIN"
