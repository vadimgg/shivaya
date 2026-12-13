package app.chant.aumnamahshivaya.graphics

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES30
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

/**
 * The mantra's three words as the session shows them under the linga, after the concept in images/text: the word in
 * carved Roman capitals (Cinzel), and beneath it the same word in Devanagari (Tiro Devanagari Sanskrit) between two fine
 * lines whose arrowheads point in to it. Drawn once into a texture that the sky shader composites (kindleFragment), with
 * the specks of light each word gathers out of and dissolves back into, as iOS's MantraAtlas: the same composition,
 * blur and specks.
 */
internal class MantraAtlas private constructor(
    /** R the letters, G a close glow, B a wide glow; the words' slots stacked (a GL texture). */
    val texture: Int,
    /** vec4 (x, y ref px within the slot, seed 0…1, word) for each speck (a GL buffer). */
    val specks: Int,
    val speckCount: Int,
    /** Half the width of each Devanagari word, ref px: the lines begin past it. */
    val devHalf: FloatArray,
) {
    data class Word(val latin: String, val devanagari: String)

    /** One word's slot of masks (`glowImage`), RGBA, its top row first: drawn off the main thread, uploaded where used. */
    class GlowImage internal constructor(val rgba: ByteBuffer, val width: Int, val height: Int)

    /** The atlas drawn, before it is handed to GL: built off the main thread (`draw`), uploaded on the sky's GL thread. */
    class Drawing internal constructor(
        val rgba: ByteBuffer,
        val width: Int,
        val height: Int,
        val specks: FloatArray,
        val devHalf: FloatArray,
    )

    companion object {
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
        const val split = Tokens.Mantra.split              // above it the word, below it the Devanagari line
        const val latinSize = Tokens.Mantra.latinSize
        const val latinTracking = Tokens.Mantra.latinTracking   // in em
        const val devaSize = Tokens.Mantra.devanagariSize
        const val capHeight = Tokens.Mantra.capHeight      // Cinzel's capitals at 48 pt, roughly

        /** The atlas drawn with the shared fonts: the compositions, their glows and the specks. Slow: off the main thread. */
        fun draw(resources: Resources): Drawing {
            val s = scale
            val w = (slotWidth * s).toInt()
            val h = (slotHeight * s).toInt()
            val rgba = ByteBuffer.allocateDirect(w * h * 4 * words.size).order(ByteOrder.nativeOrder())
            val specks = ArrayList<Float>()
            val devHalf = FloatArray(words.size)
            val rng = SpeckRandom(108u)
            val title = resources.getFont(Fonts.title)
            val devanagari = resources.getFont(Fonts.devanagari)

            // each word drawn and blurred on a worker of its own (SkyContext's); the specks then in order, from one
            // generator
            val drawn = words.indices.map { i ->
                SkyContext.submit {
                    draw(words[i], w, h, title, devanagari).also { (ink, _) -> writeMasks(ink, w, h, rgba, i * w * h * 4) }
                }
            }.map { it.get() }
            for ((i, word) in drawn.withIndex()) {
                val (ink, half) = word
                devHalf[i] = (half * s).toFloat()
                // specks: points of the letters themselves, more for the word than for its Devanagari line
                val splitY = (split * s).toInt()
                for ((region, count) in listOf(0 until splitY to composition.wordSpecks.toInt(),
                    splitY until h to composition.devanagariSpecks.toInt())) {
                    val inside = ArrayList<Int>()          // y * w + x, row by row
                    for (y in region) for (x in 0 until w) if (ink[y * w + x] > 0.5f) inside.add(y * w + x)
                    if (inside.isEmpty()) continue
                    repeat(count) {
                        val p = inside[(rng.next() * inside.size).toInt() % inside.size]
                        specks.add((p % w).toFloat() + 0.5f)
                        specks.add((p / w).toFloat() + 0.5f)
                        specks.add(rng.next().toFloat())
                        specks.add(i.toFloat())
                    }
                }
            }
            rgba.rewind()
            return Drawing(rgba, w, h * words.size, specks.toFloatArray(), devHalf)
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
            val (ink, _) = draw(word, w, h, title, devanagari, subline)
            val rgba = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            writeMasks(ink, w, h, rgba, 0)
            rgba.rewind()
            return GlowImage(rgba, w, h)
        }

        /** The drawn atlas as a GL texture and buffer, on the sky's GL thread with its context current. */
        fun upload(drawing: Drawing): MantraAtlas {
            val texture = SkyContext.texture(SkyContext.Pixels(drawing.rgba, drawing.width, drawing.height),
                srgb = false, mipmaps = false)
            val names = IntArray(1)
            GLES30.glGenBuffers(1, names, 0)
            val specks = names[0]
            val data = ByteBuffer.allocateDirect(drawing.specks.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            data.put(drawing.specks).rewind()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, specks)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, drawing.specks.size * 4, data, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            return MantraAtlas(texture, specks, drawing.specks.size / 4, drawing.devHalf)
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

        /** One word's composition as coverage 0…1, and the Devanagari word's half width in points. */
        private fun draw(
            word: Word, w: Int, h: Int, title: Typeface, devanagari: Typeface, subline: Double = MantraAtlas.subline,
        ): Pair<FloatArray, Double> {
            val s = scale.toFloat()
            val bitmap = createBitmap(w, h, Bitmap.Config.ALPHA_8)
            val canvas = Canvas(bitmap)             // px, y down: each point below is drawn at `s` px a point
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true; color = android.graphics.Color.WHITE }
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
            paint.typeface = devanagari
            paint.textSize = (devaSize * s).toFloat()
            val ink = RectF()
            Path().also { paint.getTextPath(word.devanagari, 0, word.devanagari.length, 0f, 0f, it) }.computeBounds(ink, true)
            canvas.drawText(word.devanagari, (cx * s).toFloat() - ink.centerX(), (subline * s).toFloat() - ink.centerY(), paint)

            // the fine lines either side, fading outward, their arrowheads pointing in to it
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

            val stride = bitmap.rowBytes
            val bytes = ByteBuffer.allocateDirect(stride * h)
            bitmap.copyPixelsToBuffer(bytes)
            bitmap.recycle()
            val coverage = FloatArray(w * h) { (bytes.get((it / w) * stride + it % w).toInt() and 0xFF) / 255f }
            return coverage to half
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
}

/** SplitMix64: a small deterministic generator, so the specks fall the same way on both platforms (iOS's SpeckRandom). */
internal class SpeckRandom(private var state: ULong) {
    fun next(): Double {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        return ((z xor (z shr 31)) shr 11).toDouble() / (1uL shl 53).toDouble()
    }
}
