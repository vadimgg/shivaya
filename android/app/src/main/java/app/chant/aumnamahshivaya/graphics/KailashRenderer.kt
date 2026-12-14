package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES30
import android.util.Log
import androidx.compose.ui.geometry.Offset
import app.chant.aumnamahshivaya.animation.smoothstep
import kotlin.math.exp

/**
 * Draws "Shiva Shiva"'s third picture, Kailash beneath the Milky Way (the GLSL port of Kailash.metal,
 * android/app/src/main/shaders), from the layers tools/kailash.py writes, as iOS's KailashRenderer. The picture fills
 * the screen's height, centred, as Aum Namah Shivaya's painting does, so Kailash stands where its linga stands on every
 * phone. A bloom lies over it all: the picture is drawn apart, its bright light blurred at a quarter and an eighth of
 * its size, and laid back over it (Kailash.metal's bloom*), so whatever is bright glows softly, as the concept's snow
 * does. Made and used on the sky's GL thread (SkyContext).
 */
internal class KailashRenderer private constructor(
    /** The canvas the layers are drawn on (px, kailash.json's): Kailash.metal's geometry is measured in these. */
    val size: Pair<Double, Double>,
    private val picture: SkyProgram,
    private val bright: Bloom,
    private val blur: Bloom,
    private val compose: Bloom,
    /** The layers, in Kailash.metal's texture order. */
    private val textures: IntArray,
    /** The glow's targets' format: half floats where the GPU can draw into them, bytes otherwise. */
    private val glowFormat: GlowFormat,
) {
    /** The start screen's crown reveal (ChantChange): where it opens from (fractions of the screen), how far, how soft. */
    data class Reveal(val origin: Offset, val radius: Float, val feather: Float, val sky: Float, val stars: Float)

    /** The glow's targets: finer than the picture's 8 bits where the GPU can draw them, so its soft edges never band. */
    private enum class GlowFormat(val internal: Int, val type: Int) {
        HALF_FLOAT(GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT),
        BYTES(GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE),
    }

    /**
     * Kailash.glsl's KailashU, field for field in its order, named as there (KailashUniformsTest checks the names
     * against the shader's struct).
     */
    @Suppress("EnumEntryName")
    internal enum class Field {
        w, h, ox, oy, s, clock, aware, shiva,
        crownX, crownY, crownRadius, crownFeather,
        skyVisibility, starVisibility,
        stormTime, stormBeat, stormAmount, windPush, windSwept,
        gustAge, gustReach,
        stormColumns, stormRows, stormChroma, stormBlend,
        stormTileAX, stormTileAY, stormTileBX, stormTileBY,
        stormFrameMix,
    }

    /**
     * kailashFragment and its KailashU (`u`): its locations looked up once, its samplers pointed at their units once
     * (the layers in order, then the storm's two planes), and its values filled each frame into one array.
     */
    private val u = UniformFields(picture, "u", Field.entries)

    init {
        GLES30.glUseProgram(picture.name)
        PICTURE_SAMPLERS.forEachIndexed { unit, sampler -> picture.sampler(sampler, unit) }
    }

    /** Kailash.glsl's BloomU, field for field in its order: each set as "b.<uniform>". */
    internal enum class BloomField(val uniform: String) {
        TEXEL("texel"), STEP("step"), THRESHOLD("threshold"), BOTTOM_SHADE("bottomShade"),
    }

    /**
     * One of the bloom's programs and its BloomU (`b`): its locations looked up once, its `samplers` pointed at units
     * 0, 1, … once.
     */
    private class Bloom(val program: SkyProgram, samplers: List<String>) {
        private val locations = IntArray(BloomField.entries.size) { program.location("b." + BloomField.entries[it].uniform) }

        operator fun get(field: BloomField): Int = locations[field.ordinal]

        init {
            GLES30.glUseProgram(program.name)
            samplers.forEachIndexed { unit, sampler -> program.sampler(sampler, unit) }
        }
    }

    private val blurTaps = blur.program.location("taps[0]")

    /** The picture drawn apart and its glow's steps, at one drawable size (made again when it changes). */
    private class Scratch(val scene: SkyTarget, val near: SkyTarget, val nearBlur: SkyTarget, val far: SkyTarget, val farBlur: SkyTarget) {
        val targets get() = listOf(scene, near, nearBlur, far, farBlur)
    }

    private var scratch: Scratch? = null

    /**
     * Draws the picture with its bloom into the current surface (`w` × `h` px), filling it; false if its offscreen
     * targets couldn't be made.
     */
    fun draw(
        w: Int, h: Int, clock: Double, light: KailashLight, stormAtlas: StormAtlas? = null, reveal: Reveal? = null,
        bottomShade: Float = 0f,
    ): Boolean {
        val scratch = scratch(w, h) ?: return false
        val atlas = stormAtlas?.takeUnless { it.isReleased }
        scratch.scene.begin()
        encode(clock, w.toDouble(), h.toDouble(), light, atlas, reveal)
        // its bright light at a quarter of its size, blurred both ways (σ 3 px there ≈ 12 on the screen)
        val scene = scratch.scene
        val near = scratch.near
        val far = scratch.far
        near.begin()
        run(bright, near.texelX, near.texelY, scene.texelX, scene.texelY, scene)
        blurGlow(near, scratch.nearBlur, nearKernel)
        // and at an eighth, wider (σ 4 px there ≈ 32 on the screen)
        far.begin()
        run(bright, far.texelX, far.texelY, near.texelX * 0.5f, near.texelY * 0.5f, near, threshold = -1f)
        blurGlow(far, scratch.farBlur, farKernel)
        // back to the view's own surface, as SkyContext.present left it, after the offscreen passes
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, w, h)
        run(compose, 1f / w, 1f / h, 0f, 0f, scene, near, far, bottomShade = bottomShade)
        return true
    }

    /** Lets go of the offscreen targets (on the GL thread): the surface they were the size of has gone. */
    fun releaseScratch() {
        scratch?.let(::delete)
        scratch = null
    }

    /** The offscreen targets at `w` × `h` px, made again when the size changes; null if they can't be made. */
    private fun scratch(w: Int, h: Int): Scratch? {
        scratch?.let { if (it.scene.width == w && it.scene.height == h) return it }
        releaseScratch()
        return makeScratch(w, h)?.also { scratch = it }
    }

    /** The offscreen targets at `w` × `h` px in the glow's format; null (with none kept) if one can't be made. */
    private fun makeScratch(w: Int, h: Int): Scratch? {
        val made = listOf(
            SkyTarget.create(w, h, GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE),
            SkyTarget.create(w / 4, h / 4, glowFormat.internal, glowFormat.type),
            SkyTarget.create(w / 4, h / 4, glowFormat.internal, glowFormat.type),
            SkyTarget.create(w / 8, h / 8, glowFormat.internal, glowFormat.type),
            SkyTarget.create(w / 8, h / 8, glowFormat.internal, glowFormat.type),
        )
        if (made.any { it == null }) {
            made.filterNotNull().forEach(SkyTarget::release)
            Log.w(TAG, "Kailash's offscreen targets couldn't be made at $w × $h in ${glowFormat.name}")
            return null
        }
        val (scene, near, nearBlur, far, farBlur) = made.map { it!! }
        return Scratch(scene, near, nearBlur, far, farBlur)
    }

    private fun delete(scratch: Scratch) = scratch.targets.forEach(SkyTarget::release)

    /**
     * One of the bloom's passes, with Kailash.metal's BloomU (`b`: the target's texel and the step, across and down),
     * reading `source` (and, for the compose pass, `near` and `far`) on the units its samplers point at.
     */
    private fun run(
        bloom: Bloom, texelX: Float, texelY: Float, stepX: Float, stepY: Float, source: SkyTarget,
        near: SkyTarget? = null, far: SkyTarget? = null, threshold: Float = 0f, bottomShade: Float = 0f,
    ) {
        GLES30.glUseProgram(bloom.program.name)
        GLES30.glUniform2f(bloom[BloomField.TEXEL], texelX, texelY)
        GLES30.glUniform2f(bloom[BloomField.STEP], stepX, stepY)
        GLES30.glUniform1f(bloom[BloomField.THRESHOLD], threshold)
        GLES30.glUniform1f(bloom[BloomField.BOTTOM_SHADE], bottomShade)
        SkyContext.bindTexture(0, source.texture)
        if (near != null) SkyContext.bindTexture(1, near.texture)
        if (far != null) SkyContext.bindTexture(2, far.texture)
        SkyContext.drawFullScreen()
    }

    private fun blurGlow(texture: SkyTarget, scratch: SkyTarget, kernel: FloatArray) {
        GLES30.glUseProgram(blur.program.name)
        GLES30.glUniform2fv(blurTaps, kernel.size / 2, kernel, 0)
        scratch.begin()
        run(blur, scratch.texelX, scratch.texelY, texture.texelX, 0f, texture)
        texture.begin()
        run(blur, texture.texelX, texture.texelY, 0f, scratch.texelY, scratch)
    }

    /** The picture itself (kailashFragment), its KailashU set field by field, as iOS's encode sets it. */
    private fun encode(clock: Double, w: Double, h: Double, light: KailashLight, atlas: StormAtlas?, reveal: Reveal?) {
        val s = h / size.second
        val storm = light.storm
        val clip = atlas?.storm
        val atlasTime = storm?.atlasTime ?: 0.0
        val beat = atlasTime - (clip?.leadIn ?: 0.0)
        val wind = if (storm == null) ShivaWind.calm else ShivaWind.at(beat, storm.phraseIndex)
        u[Field.w] = w
        u[Field.h] = h
        u[Field.ox] = w / 2 - size.first / 2 * s
        u[Field.oy] = 0.0
        u[Field.s] = s
        u[Field.clock] = clock % 3600
        u[Field.aware] = light.aware
        u[Field.shiva] = light.shiva
        u[Field.crownX] = reveal?.origin?.x ?: 0f
        u[Field.crownY] = reveal?.origin?.y ?: 0f
        u[Field.crownRadius] = reveal?.radius ?: 0f
        u[Field.crownFeather] = reveal?.feather ?: 0f
        u[Field.skyVisibility] = reveal?.sky ?: 1f
        u[Field.starVisibility] = reveal?.stars ?: 1f
        u[Field.stormTime] = storm?.time ?: 0.0
        u[Field.stormBeat] = beat
        u[Field.stormAmount] = storm?.amount ?: 0.0
        u[Field.windPush] = wind.push
        u[Field.windSwept] = wind.swept
        u[Field.gustAge] = light.gust
        u[Field.gustReach] = if (light.gust >= 0) ShivaGusts.reach(age = light.gust) else -1.0
        val columns = clip?.columns ?: 1
        val last = (clip?.frames ?: 1) - 1
        val frame = (atlasTime * (clip?.fps ?: 1.0)).coerceIn(0.0, last.toDouble())
        val first = frame.toInt()
        val next = minOf(first + 1, last)
        u[Field.stormColumns] = columns.toDouble()
        u[Field.stormRows] = (clip?.rows ?: 1).toDouble()
        u[Field.stormChroma] = if (atlas?.chroma == null) 0.0 else 1.0
        u[Field.stormBlend] = if (clip == null) 0.0 else {
            smoothstep(0.0, 3.15, atlasTime) * (1 - smoothstep(clip.length - 0.72, clip.length - 0.04, atlasTime))
        }
        u[Field.stormTileAX] = (first % columns).toDouble()
        u[Field.stormTileAY] = (first / columns).toDouble()
        u[Field.stormTileBX] = (next % columns).toDouble()
        u[Field.stormTileBY] = (next / columns).toDouble()
        u[Field.stormFrameMix] = frame - first
        GLES30.glUseProgram(picture.name)
        u.upload()
        for (i in textures.indices) SkyContext.bindTexture(i, textures[i])
        SkyContext.bindTexture(LAYERS.size, atlas?.blue ?: textures[0])
        SkyContext.bindTexture(LAYERS.size + 1, atlas?.chroma ?: textures[0])
        SkyContext.drawFullScreen()
    }

    /** A layer: its file (kailash-`file`.png) and its sampler in kailashFragment. */
    private class Layer(val file: String, val sampler: String)

    companion object {
        private const val TAG = SKY_LOG

        private val nearKernel = gaussianKernel(sigma = 3.0)
        private val farKernel = gaussianKernel(sigma = 4.0)

        /** Collapse the 25 taps into a center tap and six linearly filtered pairs on each side. */
        private fun gaussianKernel(sigma: Double): FloatArray {
            val weights = DoubleArray(13) { i -> exp(-i.toDouble() * i / (2 * sigma * sigma)) }
            val total = 2 * weights.sum() - weights[0]
            val pairs = FloatArray(14)
            pairs[1] = (weights[0] / total).toFloat()
            for (pair in 1..6) {
                val first = pair * 2 - 1
                val combined = weights[first] + weights[first + 1]
                pairs[pair * 2] = (first + weights[first + 1] / combined).toFloat()
                pairs[pair * 2 + 1] = (combined / total).toFloat()
            }
            return pairs
        }

        /** A target's one attachment, its colour: what each pass drops before drawing. */

        /** Kailash.metal's textures, in its order. */
        private val LAYERS = listOf(
            Layer("sky", "sky"), Layer("shiva", "shiva"), Layer("stars", "stars"), Layer("mountain", "mountain"),
            Layer("mist", "mist"), Layer("halo", "halo"), Layer("shiva2", "shiva2"), Layer("shiva3", "shiva3"),
            Layer("snow-ridges", "snowRidges"),
        )

        /** kailashFragment's samplers in its order, each on the unit of its place: the layers, then the storm's planes. */
        internal val PICTURE_SAMPLERS = LAYERS.map { it.sampler } + listOf("stormPass", "stormChroma")

        /** bloomBright's and bloomBlur's one sampler, and bloomCompose's three, on units 0, 1, 2. */
        internal val BLOOM_SAMPLERS = listOf("src")
        internal val COMPOSE_SAMPLERS = listOf("scene", "near", "far")

        /** What the renderer is made from, prepared off the GL thread (`prepare`): kailash.json's numbers and the layers. */
        class Parts internal constructor(val tuning: KailashTuning, val images: List<Bitmap>) {
            /**
             * Recycles the layers not yet uploaded (uploading recycles each): the renderer couldn't be made with them
             * (GlOnce.load's `discard`). Any thread; recycling one twice does nothing.
             */
            fun release() = images.forEach(Bitmap::recycle)
        }

        /**
         * The renderer's work that needs no GL, off the GL thread: the layers decoded at once (SkyContext.decodeAll).
         * Null, with the reason in the log, if anything is missing.
         */
        fun prepare(assets: AssetManager): Parts? {
            val tuning = KailashTuning.current(assets) ?: run {
                Log.e(TAG, "kailash.json is missing or malformed: Kailash's sky stays black")
                return null
            }
            val images = SkyContext.decodeAll(assets, LAYERS.map { "kailash-${it.file}.png" }) ?: run {
                Log.e(TAG, "A Kailash layer is missing: Kailash's sky stays black")
                return null
            }
            return Parts(tuning, images)
        }

        /**
         * The renderer from its prepared `parts`, on the sky's GL thread with its context current: the programs built
         * and the layers uploaded with mipmaps, read as stored (display values: the shader composes in them, as the
         * painting is). Null, with the reason in the log, if a program doesn't build. If one doesn't (or anything
         * throws), the programs already built and the layers already uploaded are deleted and the rest recycled, so
         * nothing it made is left behind.
         */
        fun create(assets: AssetManager, parts: Parts): KailashRenderer? {
            val built = mutableListOf<SkyProgram>()
            val uploaded = mutableListOf<Int>()
            var renderer: KailashRenderer? = null
            fun program(fragment: String) =
                SkyContext.skyProgram(assets, "kailashVertex.vert", fragment)?.also(built::add)
            try {
                val picture = program("kailashFragment.frag") ?: return null
                val bright = program("bloomBright.frag")?.let { Bloom(it, BLOOM_SAMPLERS) } ?: return null
                val blur = program("bloomBlur.frag")?.let { Bloom(it, BLOOM_SAMPLERS) } ?: return null
                val compose = program("bloomCompose.frag")?.let { Bloom(it, COMPOSE_SAMPLERS) } ?: return null
                val textures = parts.images.map { SkyContext.texture(it, srgb = false, mipmaps = true).also(uploaded::add) }
                // the mist drifts sideways, repeating (Kailash.metal's `sideways` sampler)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[LAYERS.indexOfFirst { it.file == "mist" }])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                val canvas = parts.tuning.canvas
                renderer = KailashRenderer(
                    canvas[0] to canvas[1], picture, bright, blur, compose, textures.toIntArray(), glowFormat(),
                )
                return renderer
            } finally {
                if (renderer == null) {
                    for (program in built) GLES30.glDeleteProgram(program.name)
                    if (uploaded.isNotEmpty()) GLES30.glDeleteTextures(uploaded.size, uploaded.toIntArray(), 0)
                    parts.release()
                }
            }
        }

        /**
         * Half floats for the glow, if the GPU can draw into them (an extension in GL ES 3.0, and a 1 × 1 target of
         * them complete); otherwise bytes.
         */
        private fun glowFormat(): GlowFormat {
            if (!SkyTarget.supportsHalfFloat()) {
                Log.w(TAG, "No half-float targets: Kailash's glow is kept in 8 bits")
                return GlowFormat.BYTES
            }
            val probe = SkyTarget.create(1, 1, GlowFormat.HALF_FLOAT.internal, GlowFormat.HALF_FLOAT.type) ?: run {
                Log.w(TAG, "Half-float targets aren't complete: Kailash's glow is kept in 8 bits")
                return GlowFormat.BYTES
            }
            probe.release()
            return GlowFormat.HALF_FLOAT
        }
    }
}
