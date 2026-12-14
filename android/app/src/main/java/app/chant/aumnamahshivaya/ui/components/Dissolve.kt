package app.chant.aumnamahshivaya.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Dissolves the content (iOS: Dissolve): at `amount` 1 it has drifted `rise` dp up (down if negative), spread a little,
 * blurred and faded away; at 0 it is in place. The blur draws on Android 12 and later; before, it only drifts and fades.
 * `amount` is read as the layer is drawn, so its animation composes nothing.
 */
internal fun Modifier.dissolve(amount: () -> Float, rise: Float = 12f, spread: Float = 0.05f, blur: Float = 4f): Modifier =
    graphicsLayer {
        val amount = amount()
        scaleX = 1 + spread * amount
        translationY = -rise.dp.toPx() * amount
        alpha = 1 - amount
        val radius = blur.dp.toPx() * amount
        renderEffect = if (radius > 0 && amount < 1) BlurEffect(radius, radius, TileMode.Decal) else null
        // Wide rows can fade their text and controls directly. Only the small titles blur.
        compositingStrategy = if (radius > 0 && amount < 1) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
        transformOrigin = TransformOrigin.Center
    }
