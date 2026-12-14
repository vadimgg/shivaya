package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES30
import android.util.Log

/**
 * Draws Aum's artwork (the GLSL port of Kindle.metal, android/app/src/main/shaders) for the screens'
 * skies, as iOS's KindleRenderer: the painting's placement, its textures and the draw. Made and used on the sky's GL
 * thread (SkyContext).
 */
internal class KindleRenderer private constructor(
    private val aum: AumTuning,
    private val program: SkyProgram,
    private val frameDetails: FrameDetails?,
    private val frames: IntArray,
    private val rest: Int,
    restingBand: IntRange,
    private val map: Int,
    private val marks: Int,
) {
    private val u = UniformFields(program, "u", KindleUniforms.entries)
    private val rimOnlyLocation = program.location("rimOnly")
    private val useFrameDetails = program.location("useFrameDetails")

    init {
        GLES30.glUseProgram(program.name)
        program.sampler("map", MAP)
        program.sampler("marks", MARKS)
        for (i in 0 until 5) program.sampler("layer[$i]", LAYERS + i)
        program.sampler("rest", REST)
        program.sampler("frameDetails", FRAME_DETAILS)
        GLES30.glUniform2f(program.location("restingBand"), restingBand.first.toFloat(), (restingBand.last + 1).toFloat())
        GLES30.glUseProgram(0)
    }

    /** Draw this screen's painting, with the linga's foot centred at [baseY] of its height. */
    fun draw(l: KindleLight, width: Int, height: Int, baseY: Double) {
        val detailsTexture = if (!l.isStill && (l.presence + l.resting >= 0.001 || l.fall > l.dropTime)) {
            frameDetails?.draw(l, aum.dropImpact[1].toFloat())
        } else null
        if (detailsTexture != null) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, width, height)
        }
        val w = width.toDouble()
        val h = height.toDouble()
        val rimOnly = l.isRimAlone && l.progress == 0.0
        val placed = KindlePlacement.placement(aum, w, h, baseY)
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
        GLES30.glUniform1i(useFrameDetails, if (detailsTexture != null) 1 else 0)
        SkyContext.bindTexture(FRAME_DETAILS, detailsTexture ?: 0)
        SkyContext.bindTexture(MARKS, marks)
        SkyContext.bindTexture(REST, rest)
        if (!rimOnly) {
            SkyContext.bindTexture(MAP, map)
            for (i in 0 until 5) SkyContext.bindTexture(LAYERS + i, frames[i])
        }
        SkyContext.drawFullScreen()
    }

    /** The first row holds angular noise. The second holds the endpoints and brightness of each splash streak. */
    private class FrameDetails(private val program: SkyProgram, private val target: SkyTarget) {
        private val sampleTime = program.location("sampleTime")
        private val geometry = program.location("geometry")

        /** Lets go of the program and the target (on the GL thread). */
        fun release() {
            target.release()
            GLES30.glDeleteProgram(program.name)
        }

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

    /** Must match KindleU in Kindle.glsl, field for field (iOS's KindleUniforms): its fields, named as there. */
    @Suppress("EnumEntryName")
    private enum class KindleUniforms {
        w, h, ox, oy, s, iw, ih, progress, gain, presence, voice, energy, clock, entering, fall, fallTime, charge, fed,
        glowing, cosmos, seed, resting, dropTop, quiet, quietRim, dim, hang, pull, impactX, impactY,
    }

    companion object {
        private const val TAG = SKY_LOG

        /** The painting's texture units, as iOS's encode indexes its fragment textures. */
        private const val MAP = 0
        private const val MARKS = 1
        private const val LAYERS = 3
        private const val RESTING_INDEX = 5
        private const val REST = 8
        private const val FRAME_DETAILS = 9

        /**
         * What the renderer is made from, prepared off the GL thread (`prepare`): aum.json's numbers, the painting's
         * textures uploaded (the five layers of light, the rest, the map and the marks).
         */
        class Parts internal constructor(
            val aum: AumTuning,
            val layers: IntArray,
            val rest: Int,
            val restingBand: IntRange,
            val map: Int,
            val marks: Int,
        ) {
            /**
             * Lets go of the textures (on the GL thread): the renderer couldn't be made with them (GlOnce.load's
             * `discard`).
             */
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
         * The renderer's work off the GL thread (on SkyContext's workers): the textures
         * decoded, then each texture's pixels copied out and uploaded, each upload a step of its own on the GL thread
         * (SkyContext.step), so the other skies draw between them. Null, with the reason in the log, if anything is
         * missing.
         */
        fun prepare(assets: AssetManager): Parts? {
            val aum = AumTuning.current(assets) ?: run {
                Log.e(TAG, "aum.json is missing or malformed: the sky stays black")
                return null
            }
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
            val textures = ArrayList<Int>(bitmaps.size)
            try {
                for ((i, bitmap) in bitmaps.withIndex()) {
                    textures += when (i) {
                        in 0..5 -> upload(bitmap, srgb = true, mipmaps = true)            // the layers and the rest
                        6 -> upload(bitmap, srgb = false, mipmaps = false)                // the map
                        else -> upload(bitmap, srgb = false, mipmaps = true)              // the marks
                    } ?: throw NoContext()                                                // black anyway
                }
            } catch (error: Exception) {
                // the textures made so far and the bitmaps not yet copied out are let go of, not left to leak
                bitmaps.forEach(Bitmap::recycle)
                if (error is NoContext) return null                                   // those went with the context
                val made = textures.toIntArray()
                if (made.isNotEmpty()) SkyContext.run { GLES30.glDeleteTextures(made.size, made, 0) }
                throw error
            }
            return Parts(
                aum = aum,
                layers = textures.subList(0, 5).toIntArray(),
                rest = textures[RESTING_INDEX],
                restingBand = restingBand,
                map = textures[6],
                marks = textures[7],
            )
        }

        /** The context went before every texture was uploaded: nothing more to make (and nothing to log). */
        private class NoContext : Exception()

        /**
         * The renderer from its prepared `parts`, on the sky's GL thread with its context current: the painting's
         * program built. Null, with the reason in the log, if a program doesn't build. The textures stay `parts`', to
         * be let go of (GlOnce.load's `discard`) if this returns null or throws; what it built itself is let go of
         * here.
         */
        fun create(assets: AssetManager, parts: Parts): KindleRenderer? {
            val program = SkyContext.skyProgram(assets, "kindleVertex.vert", "kindleFragment.frag") ?: return null
            var frameDetails: FrameDetails? = null
            try {
                if (SkyTarget.supportsHalfFloat()) frameDetails = FrameDetails.create(assets)
                return KindleRenderer(
                    aum = parts.aum,
                    program = program,
                    frameDetails = frameDetails,
                    frames = parts.layers,
                    rest = parts.rest,
                    restingBand = parts.restingBand,
                    map = parts.map,
                    marks = parts.marks,
                )
            } catch (error: RuntimeException) {
                frameDetails?.release()
                GLES30.glDeleteProgram(program.name)
                throw error
            }
        }
    }
}
