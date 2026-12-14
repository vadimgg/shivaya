package app.chant.aumnamahshivaya.ui.opening

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import app.chant.aumnamahshivaya.R

/**
 * What the intro draws: the splash's own picture (splash_rim.png: Aum's rim on black, its square the middle two thirds,
 * tools/splash_rim.py), and its glow, the same picture shrunk and blurred into a soft light around the rim. Both are
 * black where there is no light, so the intro adds them onto what lies beneath (BlendMode.Plus) and never covers it.
 */
internal class IntroPictures(val rim: ImageBitmap, val glow: ImageBitmap) {
    companion object {
        /** The picture's side over its square's (the square is its middle two thirds). */
        const val PICTURE_OVER_SQUARE = 1.5f

        /**
         * Reads the picture and makes its glow, off the main thread, each uploaded ahead of its first frame; null, with
         * the reason in the log, if the picture can't be read.
         */
        fun load(resources: Resources): IntroPictures? {
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rim = runCatching { BitmapFactory.decodeResource(resources, R.drawable.splash_rim, options) }.getOrNull()
                ?: return null.also { Log.e(Intro.TAG, "splash_rim can't be read: no intro") }
            val glow = glow(rim)
            rim.prepareToDraw()
            glow.prepareToDraw()
            return IntroPictures(rim.asImageBitmap(), glow.asImageBitmap())
        }

        /**
         * The picture's glow: halved down to GLOW_SIDE px (each halving averages its 2 × 2 pixels, so the rim's thin
         * lines are kept as light, not skipped), blurred three times over (nearly Gaussian), and brightened so its
         * brightest is GLOW_PEAK. Drawn back at the picture's size, it is a wide, soft light.
         */
        private fun glow(rim: Bitmap): Bitmap {
            var small = rim
            while (small.width > GLOW_SIDE) {
                val half = small.scale(small.width / 2, small.height / 2)
                if (small !== rim) small.recycle()
                small = half
            }
            val w = small.width
            val h = small.height
            val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
            if (small !== rim) small.recycle()
            val channels = Array(3) { c -> FloatArray(w * h) { i -> (pixels[i] shr (16 - 8 * c) and 0xFF).toFloat() } }
            for (channel in channels) repeat(3) { blur(channel, w, h, GLOW_RADIUS) }
            val peak = channels.maxOf { it.max() }.coerceAtLeast(1f)
            val gain = GLOW_PEAK * 255 / peak
            for (i in pixels.indices) {
                val (r, g, b) = channels.map { (it[i] * gain).toInt().coerceIn(0, 255) }
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        /** A box blur of `radius` px, across then down, in place (its edges held). */
        private fun blur(values: FloatArray, w: Int, h: Int, radius: Int) {
            val line = FloatArray(maxOf(w, h))
            fun pass(count: Int, length: Int, index: (Int, Int) -> Int) {
                for (n in 0 until count) {
                    for (k in 0 until length) line[k] = values[index(n, k)]
                    var sum = 0f
                    for (k in -radius..radius) sum += line[k.coerceIn(0, length - 1)]
                    for (k in 0 until length) {
                        values[index(n, k)] = sum / (2 * radius + 1)
                        sum += line[(k + radius + 1).coerceAtMost(length - 1)] - line[(k - radius).coerceAtLeast(0)]
                    }
                }
            }
            pass(h, w) { row, x -> row * w + x }
            pass(w, h) { column, y -> y * w + column }
        }

        /** The glow's side, px: a sixteenth of the picture's. */
        private const val GLOW_SIDE = 72

        /** Each blur's reach (px of the glow): three of them soften the light over about a tenth of the picture. */
        private const val GLOW_RADIUS = 2

        /** The glow's brightest, of white. */
        private const val GLOW_PEAK = 0.9f
    }
}
