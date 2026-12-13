package app.chant.aumnamahshivaya.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.theme.InkText
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.TextStyle
import app.chant.aumnamahshivaya.theme.Tokens
import kotlin.math.ceil

/**
 * A quiet capsule button, as iOS's CapsuleButtonStyle: carved capitals in the accent within a fine outline of it. Its
 * text style, padding, brightness and outline's width are the place's (End & Return's, Return's). Begin, lit by the start screen's light, draws its own with the same look (CapsuleButtonStyle).
 */
@Composable
internal fun CapsuleButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle,
    vertical: Double,
    horizontal: Double,
    emphasis: Double,
    lineWidth: Double,
) {
    val ink = LocalInk.current
    val look = CapsuleButtonStyle(
        style, vertical, horizontal, tint = ink.accent(emphasis),
        outline = ink.accent(Tokens.Emphasis.outline), lineWidth = lineWidth,
    )
    Box(modifier.capsuleButton(look, enabled = true, onClick), contentAlignment = Alignment.Center) {
        InkText(title, style, look.tint)
    }
}

/**
 * The capsule buttons' look (iOS: CapsuleButtonStyle): carved capitals in `tint`, in a fine `outline` `lineWidth` dp
 * wide, over a `fill`, padded inside it.
 */
internal data class CapsuleButtonStyle(
    val textStyle: TextStyle,
    val verticalPadding: Double,
    val horizontalPadding: Double,
    val tint: Color,
    val outline: Color,
    val lineWidth: Double,
    val fill: Color = Color.Transparent,
)

/** A capsule button's shape and taps in `look`, at least a tap's size each way (MIN_TAP), around its padded words. */
internal fun Modifier.capsuleButton(look: CapsuleButtonStyle, enabled: Boolean, onClick: () -> Unit): Modifier =
    capsuleButton(look, enabled, onClick) { look }

/**
 * A capsule button's shape and taps, padded as `look` is, its outline, line width and fill as `paint` gives them as it
 * is drawn (Begin, in the light passing), so a change of them composes nothing.
 */
internal fun Modifier.capsuleButton(
    look: CapsuleButtonStyle,
    enabled: Boolean,
    onClick: () -> Unit,
    paint: () -> CapsuleButtonStyle,
): Modifier =
    defaultMinSize(minWidth = MIN_TAP, minHeight = MIN_TAP)
        .clip(Capsule)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)  // pressed, its outline dims with its words
        .outlined(paint)
        .padded(look)

/** A capsule button's look alone, for a glow drawn beneath it: no taps. */
internal fun Modifier.capsuleFace(look: CapsuleButtonStyle): Modifier = capsuleFace(look) { look }

/** A capsule button's look alone, padded as `look` is, painted as `paint` gives it as it is drawn. */
internal fun Modifier.capsuleFace(look: CapsuleButtonStyle, paint: () -> CapsuleButtonStyle): Modifier =
    defaultMinSize(minWidth = MIN_TAP, minHeight = MIN_TAP).outlined(paint).padded(look)

/**
 * The capsule's fill beneath the words and its outline over them, as Modifier.background and Modifier.border draw them
 * (the outline a whole number of px wide, at most half the capsule's height, inside its bounds), read as they are drawn.
 */
private fun Modifier.outlined(paint: () -> CapsuleButtonStyle): Modifier = drawWithContent {
    val look = paint()
    val outline = Capsule.createOutline(size, layoutDirection, this)
    drawOutline(outline, look.fill)
    drawContent()
    val stroke = minOf(ceil(look.lineWidth.dp.toPx()), ceil(size.minDimension / 2))
    if (size.minDimension <= 0f) return@drawWithContent
    if (stroke * 2 > size.minDimension) {
        drawOutline(outline, look.outline)
        return@drawWithContent
    }
    val half = stroke / 2
    val radius = (outline as Outline.Rounded).roundRect.topLeftCornerRadius
    drawRoundRect(
        look.outline, Offset(half, half), Size(size.width - stroke, size.height - stroke),
        CornerRadius(maxOf(radius.x - half, 0f), maxOf(radius.y - half, 0f)), Stroke(stroke),
    )
}

private fun Modifier.padded(look: CapsuleButtonStyle): Modifier =
    padding(vertical = look.verticalPadding.dp, horizontal = look.horizontalPadding.dp)

private val Capsule = RoundedCornerShape(percent = 50)
