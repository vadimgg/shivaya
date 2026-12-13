package app.chant.aumnamahshivaya.graphics

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import app.chant.aumnamahshivaya.theme.Fonts
import app.chant.aumnamahshivaya.theme.Tokens
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The shared iOS and Android lyric layout, rasterized once for each word. */
internal object MantraAtlas {
    data class Word(val latin: String, val devanagari: String)

    /** One word's slot of masks (`glowImage`), RGBA, its top row first: drawn off the main thread, uploaded where used. */
    class GlowImage internal constructor(val rgba: ByteBuffer, val width: Int, val height: Int)

    val words = listOf(
        Word("AUM", "ॐ"),
        Word("Namah", "नमः"),      // Cinzel's lower case is small capitals
        Word("Shivaya", "शिवाय"),
    )

    // The composition comes from the theme (Tokens.Mantra), as iOS's.
    // Layout in points of a 402 pt wide screen, drawn at 3 px a point ("ref px": a 1206 px wide screen).
    private val composition = Tokens.Mantra
    const val screenWidth = Tokens.Mantra.screenWidth
    const val scale = Tokens.Mantra.scale
    const val slotWidth = Tokens.Mantra.slotWidth      // one word's composition
    const val slotHeight = Tokens.Mantra.slotHeight
    const val baseline = Tokens.Mantra.baseline        // the Latin word's baseline, from the slot's top
    const val subline = Tokens.Mantra.subline          // the middle of the Devanagari line
    const val latinSize = Tokens.Mantra.latinSize
    const val latinTracking = Tokens.Mantra.latinTracking   // in em
    const val devaSize = Tokens.Mantra.devanagariSize
    const val capHeight = Tokens.Mantra.capHeight      // Cinzel's capitals at 48 pt, roughly

    private enum class Finish { MASK, GOLD }

    @Volatile
    private var aumWords: Map<Word, Bitmap>? = null

    /** Aum's gold gradient and halo are painted into the word once, off the main thread. */
    fun aumArtwork(resources: Resources): Map<Word, Bitmap> {
        aumWords?.let { return it }
        val title = resources.getFont(Fonts.title)
        val devanagari = resources.getFont(Fonts.devanagari)
        val pixelScale = 2f
        return words.associateWith { word ->
            createBitmap((slotWidth * pixelScale).toInt(), (slotHeight * pixelScale).toInt()).also { bitmap ->
                draw(Canvas(bitmap), word, title, devanagari, subline, pixelScale, Finish.GOLD)
                bitmap.prepareToDraw()
            }
        }.also { aumWords = it }
    }

    /**
     * One slot of letter and glow masks for a word drawn independently of the painting (R the letters, G a close
     * glow, B a wide glow, as the atlas's), its Devanagari line's middle at `subline`. Slow: off the main thread.
     */
    fun glowImage(resources: Resources, word: Word, subline: Double): GlowImage {
        val w = (slotWidth * scale).toInt()
        val h = (slotHeight * scale).toInt()
        val title = resources.getFont(Fonts.title)
        val devanagari = resources.getFont(Fonts.devanagari)
        val bitmap = createBitmap(w, h, Bitmap.Config.ALPHA_8)
        draw(Canvas(bitmap), word, title, devanagari, subline, scale.toFloat(), Finish.MASK)
        val stride = bitmap.rowBytes
        val bytes = ByteBuffer.allocateDirect(stride * h)
        bitmap.copyPixelsToBuffer(bytes)
        bitmap.recycle()
        val ink = FloatArray(w * h) { (bytes.get((it / w) * stride + it % w).toInt() and 0xFF) / 255f }
        val rgba = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        writeMasks(ink, w, h, rgba, 0)
        rgba.rewind()
        return GlowImage(rgba, w, h)
    }

    private fun writeMasks(ink: FloatArray, width: Int, height: Int, rgba: ByteBuffer, offset: Int) {
        val close = blur(ink, width, height, composition.closeGlow * scale, composition.closeGain.toFloat())
        val wide = blur(ink, width, height, composition.wideGlow * scale, composition.wideGain.toFloat())
        for (p in ink.indices) {
            val i = offset + p * 4
            rgba.put(i, min(ink[p] * 255 + 0.5f, 255f).toInt().toByte())
            rgba.put(i + 1, min(close[p] * 255 + 0.5f, 255f).toInt().toByte())
            rgba.put(i + 2, min(wide[p] * 255 + 0.5f, 255f).toInt().toByte())
            rgba.put(i + 3, 255.toByte())
        }
    }

    /** Shares the baselines, tracking and ornaments between Aum's artwork and Shiva's mask. */
    private fun draw(
        canvas: Canvas, word: Word, title: Typeface, devanagari: Typeface, subline: Double, s: Float, finish: Finish,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            color = Color.WHITE
        }
        val gold = finish == Finish.GOLD
        if (gold) {
            // Kindle's warm ivory to gold, in display sRGB, across the height of the Roman capitals.
            paint.shader = LinearGradient(
                0f, ((baseline - capHeight) * s).toFloat(), 0f, (baseline * s).toFloat(),
                0xFFFFEFCE.toInt(), 0xFFF6BC7C.toInt(), Shader.TileMode.CLAMP,
            )
            paint.setShadowLayer(7f * s, 0f, 0f, 0xBCFFAA50.toInt())
        }
        val cx = slotWidth / 2

        // the word, its letters spaced by the tracking (as Core Text's kern: after each letter, none after the last)
        paint.typeface = title
        paint.textSize = (latinSize * s).toFloat()
        val kern = (latinSize * latinTracking * s).toFloat()
        val advances = FloatArray(word.latin.length)
        paint.getTextWidths(word.latin, advances)
        val latinWidth = advances.sum() + kern * (advances.size - 1)    // px
        var x = (cx * s).toFloat() - latinWidth / 2
        for (k in word.latin.indices) {
            canvas.drawText(word.latin, k, k + 1, x, (baseline * s).toFloat(), paint)
            x += advances[k] + kern
        }

        // the Devanagari word, centred on its own ink
        paint.shader = null
        if (gold) paint.color = 0xFFFFCF8C.toInt()
        paint.typeface = devanagari
        paint.textSize = (devaSize * s).toFloat()
        val ink = RectF()
        Path().also { paint.getTextPath(word.devanagari, 0, word.devanagari.length, 0f, 0f, it) }.computeBounds(ink, true)
        canvas.drawText(word.devanagari, (cx * s).toFloat() - ink.centerX(), (subline * s).toFloat() - ink.centerY(), paint)

        // the fine lines either side, fading outward, their arrowheads pointing in to it
        paint.clearShadowLayer()
        canvas.scale(s, s)                      // points from here
        val half = ink.width() / 2.0 / s
        val inner = half + composition.lineInner
        val outer = max(latinWidth / 2.0 / s + composition.lineBeyondWord, half + composition.lineMin)
        for (side in listOf(-1.0, 1.0)) {
            val tip = cx + side * inner
            paint.alpha = 255
            canvas.drawPath(Path().apply {
                moveTo(tip.toFloat(), subline.toFloat())
                lineTo((tip + side * 6).toFloat(), (subline - 2.3).toFloat())
                lineTo((tip + side * 4.6).toFloat(), subline.toFloat())
                lineTo((tip + side * 6).toFloat(), (subline + 2.3).toFloat())
                close()
            }, paint)
            val steps = 80
            val start = 4.6
            val length = outer - inner - start
            val step = length / steps
            for (k in 0 until steps) {
                val a = k.toDouble() / steps
                val near = start + a * length
                val left = if (side > 0) tip + near else tip - near - step
                paint.alpha = ((1 - a).pow(composition.lineFade) * 255 + 0.5).toInt()
                val top = subline - composition.lineThickness / 2
                canvas.drawRect(left.toFloat(), top.toFloat(), (left + step + 0.05).toFloat(),
                    (top + composition.lineThickness).toFloat(), paint)
            }
        }
    }

    /**
     * A gaussian blur, scaled by `gain` (so faint glow keeps its precision in 8 bits): along the rows, then the
     * columns, nothing beyond the edges, as iOS's vImageSepConvolve with a background of 0.
     */
    private fun blur(src: FloatArray, w: Int, h: Int, sigma: Double, gain: Float): FloatArray {
        val r = ceil(sigma * 3).toInt()
        val kernel = FloatArray(2 * r + 1) { exp(-((it - r) * (it - r)).toDouble() / (2 * sigma * sigma)).toFloat() }
        val sum = kernel.sum()
        for (k in kernel.indices) kernel[k] /= sum
        // along the rows, each lit pixel spreading its light (most of the slot is dark); each row's light spans
        // from[y] … to[y] (empty while from > to)
        val rows = FloatArray(src.size)
        val from = IntArray(h) { w }
        val to = IntArray(h) { -1 }
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val v = src[row + x]
                if (v == 0f) continue
                from[y] = min(from[y], max(x - r, 0))
                to[y] = max(to[y], min(x + r, w - 1))
                for (k in max(-r, -x)..min(r, w - 1 - x)) rows[row + x + k] += v * kernel[k + r]
            }
        }
        // then down the columns, row by row
        val out = FloatArray(src.size)
        for (y in 0 until h) {
            val row = y * w
            for (k in max(-r, -y)..min(r, h - 1 - y)) {
                val source = y + k
                if (from[source] > to[source]) continue
                val weight = kernel[k + r]
                val at = source * w
                for (x in from[source]..to[source]) out[row + x] += rows[at + x] * weight
            }
            for (x in 0 until w) out[row + x] = min(out[row + x] * gain, 1f)
        }
        return out
    }
}
