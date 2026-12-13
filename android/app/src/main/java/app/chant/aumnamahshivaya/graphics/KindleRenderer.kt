package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES30
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

/**
 * Draws the sky and the mantra's words (the GLSL port of Kindle.metal, android/app/src/main/shaders) for the screens'
 * skies, as iOS's KindleRenderer: the painting's placement, its textures and the draw. Made and used on the sky's GL
 * thread (SkyContext).
 */
internal class KindleRenderer private constructor(
    private val aum: AumTuning,
    private val program: SkyProgram,
    private val compositeProgram: SkyProgram?,
    private val frameDetails: FrameDetails?,
    private val speckProgram: SkyProgram,
    private val frames: IntArray,
    private val rest: Int,
    restingBand: IntRange,
    private val map: Int,
    private val marks: Int,
    private val atlas: MantraAtlas,
) {
    /** The specks' vertex array (the painting's triangle is SkyContext's full-screen one). */
    private val speckVertices = IntArray(1).also { GLES30.glGenVertexArrays(1, it, 0) }[0]

    /** KindleU and TextU in the painting's program, and TextU in the specks': their locations looked up once. */
    private val u = UniformFields(program, "u", KindleUniforms.entries)
    private val rimOnlyLocation = program.location("rimOnly")
    private val capturePainting = program.location("capturePainting")
    private val captureDisplay = program.location("captureDisplay")
    private val useFrameDetails = program.location("useFrameDetails")
    private val text = TextFields(program, "text")
    private val speckText = TextFields(speckProgram, "t")
    private val compositeText = compositeProgram?.let { TextFields(it, "text") }
    private val compositeDim = compositeProgram?.location("dim") ?: -1
    private val compositeDisplay = compositeProgram?.location("useDisplayPainting") ?: -1
    private val compositeWords = compositeProgram?.location("wordsVisible") ?: -1
    private var painting: SkyTarget? = null
    private var paintingUnavailable = false

    init {
        GLES30.glBindVertexArray(speckVertices)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, atlas.specks)
        GLES30.glEnableVertexAttribArray(SPECK)
        GLES30.glVertexAttribPointer(SPECK, 4, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        // the painting's textures, each on its own unit, as iOS's encode sets them by index
        GLES30.glUseProgram(program.name)
        program.sampler("map", MAP)
        program.sampler("marks", MARKS)
        program.sampler("atlas", ATLAS)
        for (i in 0 until 5) program.sampler("layer[$i]", LAYERS + i)
        program.sampler("rest", REST)
        program.sampler("frameDetails", FRAME_DETAILS)
        GLES30.glUniform2f(program.location("restingBand"), restingBand.first.toFloat(), (restingBand.last + 1).toFloat())
        compositeProgram?.let {
            GLES30.glUseProgram(it.name)
            it.sampler("painting", PAINTING)
            it.sampler("displayPainting", DISPLAY_PAINTING)
            it.sampler("atlas", ATLAS)
        }
        GLES30.glUseProgram(0)
    }

    /**
     * `w`, `h`: drawable px; the linga's foot sits at `baseY` and the words' baseline at `titleY` (fractions of the
     * height), centred. Kindle.metal's KindleU and TextU are set field by field, as iOS's encode sets them.
     */
    fun draw(l: KindleLight, w: Int, h: Int, baseY: Double, titleY: Double, resolution: SkyView.Resolution) {
        val composite = compositeProgram
        val fields = compositeText
        val target = if (resolution == SkyView.Resolution.NATIVE && composite != null && !l.isStill) {
            sessionPainting(w, h)
        } else null
        val detailsTexture = if (!l.isStill && (l.presence + l.resting >= 0.001 || l.fall > l.dropTime)) {
            frameDetails?.draw(l, aum.dropImpact[1].toFloat())
        } else null
        if (target != null && composite != null && fields != null) {
            target.begin()
            paint(l, target.width.toDouble(), target.height.toDouble(), baseY, titleY, target, detailsTexture)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, w, h)
            GLES30.glUseProgram(composite.name)
            GLES30.glUniform1f(compositeDim, l.dim.toFloat())
            GLES30.glUniform1i(compositeDisplay, if (target.displayTexture != 0) 1 else 0)
            val wordsVisible = l.words.any { it.formed >= 0.001f && it.gone <= 0.999f }
            GLES30.glUniform1i(compositeWords, if (wordsVisible) 1 else 0)
            setText(fields, l, w.toDouble(), h.toDouble(), titleY)
            SkyContext.bindTexture(PAINTING, target.texture)
            SkyContext.bindTexture(DISPLAY_PAINTING, target.displayTexture)
            SkyContext.bindTexture(ATLAS, atlas.texture)
            SkyContext.drawFullScreen()
        } else {
            if (detailsTexture != null) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, w, h)
            }
            paint(l, w.toDouble(), h.toDouble(), baseY, titleY, null, detailsTexture)
        }

        val movingWord = l.words.any {
            it.formed > 0.001f && it.gone < 0.999f && (it.formed < 1f || it.devanagari < 1f || it.gone > 0f)
        }
        if (!movingWord) return
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ZERO, GLES30.GL_ONE)
        GLES30.glUseProgram(speckProgram.name)
        setText(speckText, l, w.toDouble(), h.toDouble(), titleY)
        GLES30.glBindVertexArray(speckVertices)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, atlas.speckCount)
        GLES30.glBindVertexArray(0)
    }

    private fun sessionPainting(w: Int, h: Int): SkyTarget? {
        if (paintingUnavailable) return null
        // Keep the expensive lighting pass bounded on tall displays. Words and specks still draw at window resolution.
        val scale = minOf(SkyView.Resolution.ARTWORK.scale, SESSION_PAINTING_HEIGHT.toFloat() / h)
        val width = (w * scale).roundToInt().coerceAtLeast(1)
        val height = (h * scale).roundToInt().coerceAtLeast(1)
        painting?.let { if (it.width == width && it.height == height) return it }
        releasePainting()
        val target = SkyTarget.create(width, height, GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT, withDisplayColor = true)
            ?: SkyTarget.create(width, height, GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT)
        return target.also {
            painting = it
            paintingUnavailable = it == null
            if (it == null) Log.w(TAG, "Aum's reduced painting buffer is unavailable; using the window framebuffer")
        }
    }

    fun releasePainting() {
        painting?.release()
        painting = null
    }

    private fun paint(
        l: KindleLight, w: Double, h: Double, baseY: Double, titleY: Double, target: SkyTarget?, detailsTexture: Int?,
    ) {
        val rimOnly = l.isRimAlone && l.progress == 0.0 &&
            l.words.none { it.formed >= 0.001f && it.gone <= 0.999f }
        val placed = placement(aum, w, h, baseY)
        u[KindleUniforms.w] = w
        u[KindleUniforms.h] = h
        u[KindleUniforms.ox] = placed.x
        u[KindleUniforms.oy] = placed.y
        u[KindleUniforms.s] = placed.scale
        u[KindleUniforms.iw] = aum.canvas[0]
        u[KindleUniforms.ih] = aum.canvas[1]
        u[KindleUniforms.progress] = l.progress
        u[KindleUniforms.gain] = l.gain
        u[KindleUniforms.presence] = l.presence
        u[KindleUniforms.voice] = l.voice
        u[KindleUniforms.energy] = l.energy % 3600
        u[KindleUniforms.clock] = l.clock % 3600
        u[KindleUniforms.entering] = l.entering
        u[KindleUniforms.fall] = l.fall
        u[KindleUniforms.fallTime] = l.dropTime
        u[KindleUniforms.charge] = l.charge
        u[KindleUniforms.fed] = l.fed
        u[KindleUniforms.glowing] = l.glowing
        u[KindleUniforms.cosmos] = l.cosmos
        u[KindleUniforms.seed] = l.seed
        u[KindleUniforms.resting] = l.resting
        u[KindleUniforms.dropTop] = l.dropTop
        u[KindleUniforms.quiet] = l.quiet
        u[KindleUniforms.quietRim] = l.quietRim
        u[KindleUniforms.dim] = l.dim
        u[KindleUniforms.hang] = l.hang
        u[KindleUniforms.pull] = l.pull
        u[KindleUniforms.impactX] = aum.dropImpact[0]
        u[KindleUniforms.impactY] = aum.dropImpact[1]

        GLES30.glUseProgram(program.name)
        u.upload()
        GLES30.glUniform1i(rimOnlyLocation, if (rimOnly) 1 else 0)
        GLES30.glUniform1i(capturePainting, if (target != null) 1 else 0)
        GLES30.glUniform1i(captureDisplay, if (target != null && target.displayTexture != 0) 1 else 0)
        GLES30.glUniform1i(useFrameDetails, if (detailsTexture != null) 1 else 0)
        SkyContext.bindTexture(FRAME_DETAILS, detailsTexture ?: 0)
        SkyContext.bindTexture(MARKS, marks)
        SkyContext.bindTexture(REST, rest)
        if (!rimOnly) {
            if (target == null) {
                setText(text, l, w, h, titleY)
                SkyContext.bindTexture(ATLAS, atlas.texture)
            }
            SkyContext.bindTexture(MAP, map)
            for (i in 0 until 5) SkyContext.bindTexture(LAYERS + i, frames[i])
        }
        SkyContext.drawFullScreen()
    }

    /** The first row holds angular noise. The second holds the endpoints and brightness of each splash streak. */
    private class FrameDetails(private val program: SkyProgram, private val target: SkyTarget) {
        private val sampleTime = program.location("sampleTime")
        private val geometry = program.location("geometry")

        fun draw(light: KindleLight, impactY: Float): Int {
            target.begin()
            GLES30.glUseProgram(program.name)
            GLES30.glUniform4f(
                sampleTime, (light.clock % 3600).toFloat(), (light.energy % 3600).toFloat(),
                (light.fall - light.dropTime).toFloat(), light.seed.toFloat(),
            )
            GLES30.glUniform2f(geometry, target.width.toFloat(), impactY)
            SkyContext.drawFullScreen()
            return target.texture
        }

        companion object {
            private const val SAMPLES = 1024

            fun create(assets: AssetManager): FrameDetails? {
                val target = SkyTarget.create(SAMPLES, 2, GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT) ?: return null
                val program = SkyContext.skyProgram(assets, "kindleVertex.vert", "kindleFrame.frag")
                if (program == null) {
                    target.release()
                    return null
                }
                SkyContext.bindTexture(FRAME_DETAILS, target.texture)
                // Bilinear samples straddling the ends of the row must wrap across the same direction.
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                return FrameDetails(program, target)
            }
        }
    }

    /** TextU in one program (its name there `name`): the words' vec4s and its float fields, looked up once. */
    private class TextFields(program: SkyProgram, name: String) {
        val words = IntArray(3) { program.location("$name.word[$it]") }
        val fields = UniformFields(program, name, TextUniforms.entries)
    }

    /**
     * The words' states, and where MantraAtlas's compositions sit on the drawable (Kindle.metal's TextU), into the
     * program in use.
     */
    private fun setText(text: TextFields, l: KindleLight, w: Double, h: Double, titleY: Double) {
        val ref = MantraAtlas.scale
        val k = w / (MantraAtlas.screenWidth * ref)
        for (i in 0 until 3) {
            val word = l.words[i]
            GLES30.glUniform4f(text.words[i], word.formed, word.gone, word.devanagari, atlas.devHalf[i])
        }
        val t = text.fields
        t[TextUniforms.w] = w
        t[TextUniforms.h] = h
        t[TextUniforms.k] = k
        t[TextUniforms.ox] = w / 2 - MantraAtlas.slotWidth * ref / 2 * k
        t[TextUniforms.oy] = h * titleY - MantraAtlas.baseline * ref * k
        t[TextUniforms.sw] = MantraAtlas.slotWidth * ref
        t[TextUniforms.sh] = MantraAtlas.slotHeight * ref
        t[TextUniforms.split] = MantraAtlas.split * ref
        t[TextUniforms.base] = MantraAtlas.baseline * ref
        t[TextUniforms.cap] = MantraAtlas.capHeight * ref
        // TODO: [numbers] `rise` (18 ref px: how far a word rises into place and drifts up as it goes) is tuning written
        //  inline here and in KindleRenderer.swift. Put it in aum.json's "shader" section, so shader_constants.py writes
        //  it into KindleConstants.glsl/.h as RISE, and drop TextU.rise on both platforms.
        t[TextUniforms.rise] = 18.0
        t[TextUniforms.clock] = l.clock % 3600
        t[TextUniforms.voice] = l.voice
        t.upload()
    }

    /**
     * Shiva Shiva's sung word: Kindle's shivaLyric (shivaLyric.frag, Kindle.metal's on iOS) over the word's masks, into
     * a view of its own (ShivaLyrics), with its slot's Devanagari line from `split` (pt) and its colours. Made once on
     * the sky's GL thread (`made`) and used there.
     */
    class Lyric private constructor(
        private val program: SkyProgram,
        private val atlas: Int,
        private val split: Float,
        private val light: Color,
        private val accent: Color,
    ) {
        /** shivaLyric's uniforms' locations, looked up once. */
        private class Uniforms(program: SkyProgram) {
            val width = program.location("width")
            val slot = program.location("slot")
            val slotLayout = program.location("slotLayout")
            val level = program.location("level")
            val mask = program.location("mask")
            val light = program.location("light")
            val accent = program.location("accent")
            val top = program.location("top")
            val opacity = program.location("opacity")
            val viewHeight = program.location("viewHeight")
        }

        private val u = Uniforms(program)

        init {
            GLES30.glUseProgram(program.name)
            program.sampler("atlas", 0)
            GLES30.glUseProgram(0)
        }

        /**
         * Draws the word into the current surface (`w` × `h` px, cleared: SkyContext.present), as shivaLyric fills iOS's
         * rectangle: its print `ink` and wider `glow`, the stage's soft edge `maskEdge` and its rise `offset` (pt), the
         * slot's top `top` px down the view, at `opacity`.
         */
        fun draw(w: Int, h: Int, ink: Double, glow: Double, maskEdge: Double, offset: Double, top: Float, opacity: Float) {
            GLES30.glUseProgram(program.name)
            GLES30.glUniform1f(u.width, w.toFloat())
            GLES30.glUniform2f(u.slot, MantraAtlas.slotWidth.toFloat(), MantraAtlas.slotHeight.toFloat())
            GLES30.glUniform3f(u.slotLayout, split, MantraAtlas.baseline.toFloat(), MantraAtlas.capHeight.toFloat())
            GLES30.glUniform2f(u.level, ink.toFloat(), glow.toFloat())
            GLES30.glUniform2f(u.mask, maskEdge.toFloat(), offset.toFloat())
            uniform(u.light, light)
            uniform(u.accent, accent)
            GLES30.glUniform1f(u.top, top)
            GLES30.glUniform1f(u.opacity, opacity)
            GLES30.glUniform1f(u.viewHeight, h.toFloat())
            SkyContext.bindTexture(0, atlas)
            SkyContext.drawFullScreen()
        }

        private fun uniform(location: Int, color: Color) =
            GLES30.glUniform4f(location, color.red, color.green, color.blue, color.alpha)

        companion object {
            private val lyric = GlOnce<Lyric>()

            /** The lyric's shader and masks, made once on the GL thread; null if the shader doesn't build. */
            fun made(
                assets: AssetManager, image: MantraAtlas.GlowImage, split: Double, light: Color, accent: Color,
            ): Lyric? =
                lyric.get {
                    val program = SkyContext.skyProgram(assets, "kindleVertex.vert", "shivaLyric.frag")
                    if (program == null) Log.e(TAG, "shivaLyric doesn't build: Shiva's words aren't shown")
                    program?.let {
                        val texture = SkyContext.texture(SkyContext.Pixels(image.rgba, image.width, image.height),
                            srgb = false, mipmaps = false)
                        Lyric(it, texture, split.toFloat(), light, accent)
                    }
                }
        }
    }

    /** Must match KindleU in Kindle.glsl, field for field (iOS's KindleUniforms): its fields, named as there. */
    @Suppress("EnumEntryName")
    private enum class KindleUniforms {
        w, h, ox, oy, s, iw, ih, progress, gain, presence, voice, energy, clock, entering, fall, fallTime, charge, fed,
        glowing, cosmos, seed, resting, dropTop, quiet, quietRim, dim, hang, pull, impactX, impactY,
    }

    /** Must match TextU's float fields in Kindle.glsl (iOS's TextUniforms, its words' vec4s apart), named as there. */
    @Suppress("EnumEntryName")
    private enum class TextUniforms { w, h, k, ox, oy, sw, sh, split, base, cap, rise, clock, voice }

    companion object {
        private const val TAG = SKY_LOG

        // TODO: [numbers] `fill` places the painting on every screen. It is also baked into aum.json's `splashRim` (cut
        //  from a screenshot by tools/splash_rim.py) and read by Opening and SetupScreen through placement(). Yet it is
        //  an inline 1.15 here and in KindleRenderer.swift. Move it to aum.json beside `canvas` and `base`, read through
        //  AumTuning on both platforms (and by the tool).
        /** The painting height, in screen heights. */
        const val fill = 1.15

        /** The specks' attribute (speckVertex's `speck`). */
        private const val SPECK = 0

        /** The painting's texture units, as iOS's encode indexes its fragment textures. */
        private const val MAP = 0
        private const val PAINTING = 0 // the composite program reuses the map's unit
        private const val DISPLAY_PAINTING = 1 // and the marks' unit
        private const val MARKS = 1
        private const val ATLAS = 2
        private const val LAYERS = 3
        private const val RESTING_INDEX = 5
        private const val REST = 8
        private const val FRAME_DETAILS = 9
        private const val SESSION_PAINTING_HEIGHT = 1080

        /** Where the painting lies: drawable px = (x, y) + image px × scale. */
        private class Placement(val x: Double, val y: Double, val scale: Double)

        /** The linga's foot (`aum.base`) at `baseY` of the height, centred. */
        private fun placement(aum: AumTuning, w: Double, h: Double, baseY: Double): Placement {
            val scale = h / aum.canvas[1] * fill
            return Placement(w / 2 - aum.base[0] * scale, h * baseY - aum.base[1] * scale, scale)
        }

        /** The shader's drop endpoint projected into the full drawable (`w` × `h`). */
        fun dropImpact(aum: AumTuning, w: Double, h: Double, baseY: Double): Offset {
            val placed = placement(aum, w, h, baseY)
            return Offset((placed.x + aum.dropImpact[0] * placed.scale).toFloat(),
                (placed.y + aum.dropImpact[1] * placed.scale).toFloat())
        }

        /**
         * Where `square` (image px) lies on a `w` × `h` px screen, with the linga's foot at `baseY`: its centre and side,
         * px. The painting never zooms and the stone never moves, so this is where the start screen draws it.
         */
        fun onScreen(aum: AumTuning, square: AumTuning.Square, w: Double, h: Double, baseY: Double): Pair<Offset, Double> {
            val placed = placement(aum, w, h, baseY)
            val center = Offset((placed.x + square.center[0] * placed.scale).toFloat(),
                (placed.y + square.center[1] * placed.scale).toFloat())
            return center to square.side * placed.scale
        }

        /** The image y on screen at `y` (a fraction of the screen's height), with the linga's foot at `baseY`. */
        fun imageY(aum: AumTuning, atScreenFraction: Double, baseY: Double): Double =
            aum.base[1] + (atScreenFraction - baseY) * aum.canvas[1] / fill

        /**
         * What the renderer is made from, prepared off the GL thread (`prepare`): aum.json's numbers, the painting's
         * textures uploaded (the five layers of light, the rest, the map and the marks) and the words' atlas drawn.
         */
        class Parts internal constructor(
            val aum: AumTuning,
            val layers: IntArray,
            val rest: Int,
            val restingBand: IntRange,
            val map: Int,
            val marks: Int,
            val atlas: MantraAtlas.Drawing,
        ) {
            /** Lets go of the textures (on the GL thread): the renderer couldn't be made with them. */
            fun release() {
                val textures = layers + intArrayOf(rest, map, marks)
                GLES30.glDeleteTextures(textures.size, textures, 0)
            }
        }

        /** The rim's lit rows plus room for shader drift, texture filtering and the halo. Computed once during load. */
        private fun restingBand(bitmap: Bitmap): IntRange {
            val rows = 0 until bitmap.height
            val pixels = IntArray(bitmap.width)
            fun hasLight(row: Int): Boolean {
                bitmap.getPixels(pixels, 0, bitmap.width, 0, row, bitmap.width, 1)
                // Ignore values at or below one sRGB step, around the shader's dithering floor.
                return pixels.any { (it and 0x00FEFEFE) != 0 }
            }
            val top = rows.firstOrNull(::hasLight) ?: return rows
            val bottom = rows.reversed().first(::hasLight)
            val padding = 48 // image px, covering drift, fine-light movement and filtering
            return (top - padding).coerceAtLeast(0)..(bottom + padding).coerceAtMost(rows.last)
        }

        /**
         * The renderer's work off the GL thread (on SkyContext's workers): the words' atlas drawn while the textures are
         * decoded, then each texture's pixels copied out and uploaded, each upload a step of its own on the GL thread
         * (SkyContext.step), so the other skies draw between them. Null, with the reason in the log, if anything is
         * missing.
         */
        fun prepare(assets: AssetManager, resources: Resources): Parts? {
            val aum = AumTuning.current(assets) ?: run {
                Log.e(TAG, "aum.json is missing or malformed: the sky stays black")
                return null
            }
            val drawing = SkyContext.submit { MantraAtlas.draw(resources) }
            val names = (0 until 5).map { "awaken-$it" } + listOf("awaken-rest", "awaken-map", "awaken-marks")
            val bitmaps = SkyContext.decodeAll(assets, names.map { "$it.png" }) ?: run {
                Log.e(TAG, "A Kindle texture is missing: the sky stays black")
                return null
            }
            val size = aum.canvas[0].toInt() to aum.canvas[1].toInt()
            if (bitmaps.any { it.width to it.height != size }) {
                Log.e(TAG, "The awaken-* layers must be $size px: Kindle's geometry is measured in them")
                bitmaps.forEach(Bitmap::recycle)
                return null
            }
            // the layers of light, and the stone's mask, with mipmaps: the shader reads them blurred too (the aura's
            // soft glow apart from its fine light; how near the stone)
            val restingBand = restingBand(bitmaps[RESTING_INDEX])
            fun upload(bitmap: Bitmap, srgb: Boolean, mipmaps: Boolean): Int? {
                val pixels = SkyContext.pixels(bitmap)
                return SkyContext.step { SkyContext.texture(pixels, srgb, mipmaps) }
            }
            val textures = bitmaps.mapIndexed { i, bitmap ->
                when (i) {
                    in 0..5 -> upload(bitmap, srgb = true, mipmaps = true)                // the layers and the rest
                    6 -> upload(bitmap, srgb = false, mipmaps = false)                    // the map
                    else -> upload(bitmap, srgb = false, mipmaps = true)                  // the marks
                } ?: return null                                                          // no context: black anyway
            }
            return Parts(
                aum = aum,
                layers = textures.subList(0, 5).toIntArray(),
                rest = textures[RESTING_INDEX],
                restingBand = restingBand,
                map = textures[6],
                marks = textures[7],
                atlas = drawing.get(),
            )
        }

        /**
         * The renderer from its prepared `parts`, on the sky's GL thread with its context current: the programs built
         * and the words' atlas uploaded. Null, with the reason in the log, if a program doesn't build.
         */
        fun create(assets: AssetManager, parts: Parts): KindleRenderer? {
            val program = SkyContext.skyProgram(assets, "kindleVertex.vert", "kindleFragment.frag")
            val speckProgram = SkyContext.skyProgram(assets, "speckVertex.vert", "speckFragment.frag")
            if (program == null || speckProgram == null) {
                parts.release()
                return null
            }
            val halfFloat = SkyTarget.supportsHalfFloat()
            return KindleRenderer(
                aum = parts.aum,
                program = program,
                compositeProgram = if (halfFloat) {
                    SkyContext.skyProgram(assets, "kindleVertex.vert", "kindleCompose.frag")
                } else null,
                frameDetails = if (halfFloat) FrameDetails.create(assets) else null,
                speckProgram = speckProgram,
                frames = parts.layers,
                rest = parts.rest,
                restingBand = parts.restingBand,
                map = parts.map,
                marks = parts.marks,
                atlas = MantraAtlas.upload(parts.atlas),
            )
        }
    }
}
