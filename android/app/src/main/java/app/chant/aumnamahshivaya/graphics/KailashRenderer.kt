package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES30
import android.util.Log
import androidx.compose.ui.geometry.Offset
import java.nio.ByteBuffer
import java.nio.Buffer
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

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
    private val pipeline: Picture,
    private val bright: Bloom,
    private val blur: Bloom,
    private val compose: Bloom,
    /** The layers, in Kailash.metal's texture order. */
    private val textures: IntArray,
    /** The glow's targets' format: half floats where the GPU can draw into them, bytes otherwise. */
    private val glowFormat: GlowFormat,
) {
    /**
     * The baked storm clip's planes, packed to `storm`'s numbers (KailashTuning), as GL textures (GL_R8). Let go on the
     * GL thread (`release`); a renderer given one that has been let go draws as if it had none.
     */
    class StormAtlas internal constructor(val blue: Int, val chroma: Int?, val storm: KailashTuning.Storm) {
        /** Whether its textures are still there: they go once no screen holds it (StormAtlasStore). */
        private enum class Textures { HELD, RELEASED }

        private var textures = Textures.HELD

        val isReleased: Boolean get() = textures == Textures.RELEASED

        /** Deletes its textures, on the GL thread. */
        fun release() {
            if (textures == Textures.RELEASED) return
            textures = Textures.RELEASED
            GLES30.glDeleteTextures(if (chroma != null) 2 else 1, listOfNotNull(blue, chroma).toIntArray(), 0)
        }

        /**
         * How the atlas goes into GL: each plane's tiles as stored and as uploaded, and `storm`'s grid with its tiles as
         * uploaded (smaller than kailash.json's if the atlas is scaled down to fit the GPU). The chroma plane has two
         * tiles a frame, side by side.
         */
        class Layout internal constructor(val blue: Plane, val chroma: Plane, val storm: KailashTuning.Storm) {
            val isScaled: Boolean get() = blue.isScaled
        }

        /**
         * One single-channel plane, a byte a pixel, its top row first: `columns` × `rows` tiles of `fromTile` px
         * (width, height) in its PNG, each `tile` px in its texture. It is streamed into its texture a row of tiles at a
         * time (a band), so the whole plane is never held.
         */
        data class Plane(val columns: Int, val rows: Int, val fromTile: Pair<Int, Int>, val tile: Pair<Int, Int>) {
            /** Its size in the PNG, and in the texture (px). */
            val fromWidth: Int get() = fromTile.first * columns
            val fromHeight: Int get() = fromTile.second * rows
            val width: Int get() = tile.first * columns
            val height: Int get() = tile.second * rows

            val isScaled: Boolean get() = fromTile != tile

            /** A band's bytes as read from the PNG, and as uploaded. */
            val fromBandBytes: Int get() = fromWidth * fromTile.second
            val bandBytes: Int get() = width * tile.second
        }
    }

    /** The start screen's crown reveal (ChantChange): where it opens from (fractions of the screen), how far, how soft. */
    data class Reveal(val origin: Offset, val radius: Float, val feather: Float, val sky: Float, val stars: Float)

    /** The glow's targets: finer than the picture's 8 bits where the GPU can draw them, so its soft edges never band. */
    private enum class GlowFormat(val internal: Int, val type: Int) {
        HALF_FLOAT(GLES30.GL_RGBA16F, GLES30.GL_HALF_FLOAT),
        BYTES(GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE),
    }

    /** A texture to draw into, and its framebuffer. */
    private class Target(val texture: Int, val framebuffer: Int, val width: Int, val height: Int) {
        /** One of its px in texture coordinates, across and down. */
        val texelX = 1f / width
        val texelY = 1f / height
    }

    /**
     * Kailash.glsl's KailashU, field for field in its order: each set as "u.<uniform>" (KailashUniformsTest checks the
     * names against the shader's struct).
     */
    internal enum class Field(val uniform: String) {
        W("w"), H("h"), OX("ox"), OY("oy"), S("s"), CLOCK("clock"), AWARE("aware"), SHIVA("shiva"),
        CROWN_X("crownX"), CROWN_Y("crownY"), CROWN_RADIUS("crownRadius"), CROWN_FEATHER("crownFeather"),
        SKY_VISIBILITY("skyVisibility"), STAR_VISIBILITY("starVisibility"),
        STORM_TIME("stormTime"), STORM_ATLAS_TIME("stormAtlasTime"), STORM_PHRASE_INDEX("stormPhraseIndex"),
        STORM_AMOUNT("stormAmount"), GUST_AGE("gustAge"), GUST_REACH("gustReach"),
        STORM_FRAMES("stormFrames"), STORM_FPS("stormFPS"), STORM_COLUMNS("stormColumns"), STORM_ROWS("stormRows"),
        STORM_LEAD_IN("stormLeadIn"), STORM_LENGTH("stormLength"), STORM_CHROMA("stormChroma"),
    }

    /**
     * kailashFragment and its KailashU (`u`): its locations looked up once, its samplers pointed at their units once
     * (the layers in order, then the storm's two planes), and its values filled each frame into one array.
     */
    private class Picture(val program: Int) {
        private val locations = IntArray(Field.entries.size) { location(program, "u." + Field.entries[it].uniform) }
        private val values = FloatArray(Field.entries.size)

        init {
            GLES30.glUseProgram(program)
            PICTURE_SAMPLERS.forEachIndexed { unit, sampler -> GLES30.glUniform1i(location(program, sampler), unit) }
        }

        operator fun set(field: Field, value: Double) {
            values[field.ordinal] = value.toFloat()
        }

        operator fun set(field: Field, value: Float) {
            values[field.ordinal] = value
        }

        /** Sets the values filled (the program in use). */
        fun upload() {
            for (i in values.indices) GLES30.glUniform1f(locations[i], values[i])
        }

    }

    /** Kailash.glsl's BloomU, field for field in its order: each set as "b.<uniform>". */
    internal enum class BloomField(val uniform: String) {
        TEXEL("texel"), STEP("step"), THRESHOLD("threshold"), SIGMA("sigma"), BOTTOM_SHADE("bottomShade"),
    }

    /**
     * One of the bloom's programs and its BloomU (`b`): its locations looked up once, its `samplers` pointed at units
     * 0, 1, … once.
     */
    private class Bloom(val program: Int, samplers: List<String>) {
        private val locations = IntArray(BloomField.entries.size) { location(program, "b." + BloomField.entries[it].uniform) }

        operator fun get(field: BloomField): Int = locations[field.ordinal]

        init {
            GLES30.glUseProgram(program)
            samplers.forEachIndexed { unit, sampler -> GLES30.glUniform1i(location(program, sampler), unit) }
        }
    }

    /** The picture drawn apart and its glow's steps, at one drawable size (made again when it changes). */
    private class Scratch(val scene: Target, val near: Target, val nearBlur: Target, val far: Target, val farBlur: Target) {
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
        pass(scratch.scene)
        encode(clock, w.toDouble(), h.toDouble(), light, atlas, reveal)
        // its bright light at a quarter of its size, blurred both ways (σ 3 px there ≈ 12 on the screen)
        val scene = scratch.scene
        val near = scratch.near
        val far = scratch.far
        pass(near)
        run(bright, near.texelX, near.texelY, scene.texelX, scene.texelY, scene)
        blurGlow(near, scratch.nearBlur, sigma = 3f)
        // and at an eighth, wider (σ 4 px there ≈ 32 on the screen)
        pass(far)
        run(bright, far.texelX, far.texelY, near.texelX * 0.5f, near.texelY * 0.5f, near, threshold = -1f)
        blurGlow(far, scratch.farBlur, sigma = 4f)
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
            target(w, h, GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE),
            target(w / 4, h / 4, glowFormat.internal, glowFormat.type),
            target(w / 4, h / 4, glowFormat.internal, glowFormat.type),
            target(w / 8, h / 8, glowFormat.internal, glowFormat.type),
            target(w / 8, h / 8, glowFormat.internal, glowFormat.type),
        )
        if (made.any { it == null }) {
            made.filterNotNull().forEach { delete(it) }
            Log.w(TAG, "Kailash's offscreen targets couldn't be made at $w × $h in ${glowFormat.name}")
            return null
        }
        val (scene, near, nearBlur, far, farBlur) = made.map { it!! }
        return Scratch(scene, near, nearBlur, far, farBlur)
    }

    private fun delete(scratch: Scratch) = scratch.targets.forEach { delete(it) }

    /**
     * Starts an offscreen pass into `target`. Each covers its whole target, so its old contents are dropped first
     * (Metal's `loadAction = .dontCare`): a tiling GPU (Mali, Adreno, PowerVR) then doesn't load them from memory
     * before drawing.
     */
    private fun pass(target: Target) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.framebuffer)
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR, 0)
        GLES30.glViewport(0, 0, target.width, target.height)
    }

    /**
     * One of the bloom's passes, with Kailash.metal's BloomU (`b`: the target's texel and the step, across and down),
     * reading `source` (and, for the compose pass, `near` and `far`) on the units its samplers point at.
     */
    private fun run(
        bloom: Bloom, texelX: Float, texelY: Float, stepX: Float, stepY: Float, source: Target,
        near: Target? = null, far: Target? = null, threshold: Float = 0f, sigma: Float = 0f, bottomShade: Float = 0f,
    ) {
        GLES30.glUseProgram(bloom.program)
        GLES30.glUniform2f(bloom[BloomField.TEXEL], texelX, texelY)
        GLES30.glUniform2f(bloom[BloomField.STEP], stepX, stepY)
        GLES30.glUniform1f(bloom[BloomField.THRESHOLD], threshold)
        GLES30.glUniform1f(bloom[BloomField.SIGMA], sigma)
        GLES30.glUniform1f(bloom[BloomField.BOTTOM_SHADE], bottomShade)
        bindTexture(0, source.texture)
        if (near != null) bindTexture(1, near.texture)
        if (far != null) bindTexture(2, far.texture)
        SkyContext.drawFullScreen()
    }

    private fun blurGlow(texture: Target, scratch: Target, sigma: Float) {
        pass(scratch)
        run(blur, scratch.texelX, scratch.texelY, texture.texelX, 0f, texture, sigma = sigma)
        pass(texture)
        run(blur, texture.texelX, texture.texelY, 0f, scratch.texelY, scratch, sigma = sigma)
    }

    /** The picture itself (kailashFragment), its KailashU set field by field, as iOS's encode sets it. */
    private fun encode(clock: Double, w: Double, h: Double, light: KailashLight, atlas: StormAtlas?, reveal: Reveal?) {
        val s = h / size.second
        val storm = light.storm
        val u = pipeline
        u[Field.W] = w
        u[Field.H] = h
        u[Field.OX] = w / 2 - size.first / 2 * s
        u[Field.OY] = 0.0
        u[Field.S] = s
        u[Field.CLOCK] = clock % 3600
        u[Field.AWARE] = light.aware
        u[Field.SHIVA] = light.shiva
        u[Field.CROWN_X] = reveal?.origin?.x ?: 0f
        u[Field.CROWN_Y] = reveal?.origin?.y ?: 0f
        u[Field.CROWN_RADIUS] = reveal?.radius ?: 0f
        u[Field.CROWN_FEATHER] = reveal?.feather ?: 0f
        u[Field.SKY_VISIBILITY] = reveal?.sky ?: 1f
        u[Field.STAR_VISIBILITY] = reveal?.stars ?: 1f
        u[Field.STORM_TIME] = storm?.time ?: 0.0
        u[Field.STORM_ATLAS_TIME] = storm?.atlasTime ?: 0.0
        u[Field.STORM_PHRASE_INDEX] = (storm?.phraseIndex ?: 0).toDouble()
        u[Field.STORM_AMOUNT] = storm?.amount ?: 0.0
        u[Field.GUST_AGE] = light.gust
        u[Field.GUST_REACH] = if (light.gust >= 0) ShivaGusts.reach(age = light.gust) else -1.0
        // no atlas: no frames, so the shader plays no baked storm
        u[Field.STORM_FRAMES] = (atlas?.storm?.frames ?: 0).toDouble()
        u[Field.STORM_FPS] = atlas?.storm?.fps ?: 1.0
        u[Field.STORM_COLUMNS] = (atlas?.storm?.columns ?: 1).toDouble()
        u[Field.STORM_ROWS] = (atlas?.storm?.rows ?: 1).toDouble()
        u[Field.STORM_LEAD_IN] = atlas?.storm?.leadIn ?: 0.0
        u[Field.STORM_LENGTH] = atlas?.storm?.length ?: 0.0
        u[Field.STORM_CHROMA] = if (atlas?.chroma == null) 0.0 else 1.0
        GLES30.glUseProgram(u.program)
        u.upload()
        for (i in textures.indices) bindTexture(i, textures[i])
        bindTexture(LAYERS.size, atlas?.blue ?: textures[0])
        bindTexture(LAYERS.size + 1, atlas?.chroma ?: textures[0])
        SkyContext.drawFullScreen()
    }

    /** Binds `texture` to texture unit `unit`, where its sampler already points. */
    private fun bindTexture(unit: Int, texture: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
    }

    /** A layer: its file (kailash-`file`.png) and its sampler in kailashFragment. */
    private class Layer(val file: String, val sampler: String)

    companion object {
        private const val TAG = SKY_LOG

        /** A target's one attachment, its colour: what each pass drops before drawing. */
        private val COLOR = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)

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
        class Parts internal constructor(val tuning: KailashTuning, val images: List<Bitmap>)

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
         * painting is). Null, with the reason in the log, if a program doesn't build.
         */
        fun create(assets: AssetManager, parts: Parts): KailashRenderer? {
            fun program(fragment: String) = SkyContext.program(assets, "kailashVertex.vert", fragment)
            val pipeline = program("kailashFragment.frag")?.let(::Picture) ?: return null
            val bright = program("bloomBright.frag")?.let { Bloom(it, BLOOM_SAMPLERS) } ?: return null
            val blur = program("bloomBlur.frag")?.let { Bloom(it, BLOOM_SAMPLERS) } ?: return null
            val compose = program("bloomCompose.frag")?.let { Bloom(it, COMPOSE_SAMPLERS) } ?: return null
            val textures = parts.images.map { SkyContext.texture(it, srgb = false, mipmaps = true) }
            // the mist drifts sideways, repeating (Kailash.metal's `sideways` sampler)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[LAYERS.indexOfFirst { it.file == "mist" }])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            val canvas = parts.tuning.canvas
            return KailashRenderer(canvas[0] to canvas[1], pipeline, bright, blur, compose, textures.toIntArray(), glowFormat())
        }

        /**
         * Half floats for the glow, if the GPU can draw into them (an extension in GL ES 3.0, and a 1 × 1 target of
         * them complete); otherwise bytes.
         */
        private fun glowFormat(): GlowFormat {
            val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
            if ("GL_EXT_color_buffer_half_float" !in extensions && "GL_EXT_color_buffer_float" !in extensions) {
                Log.w(TAG, "No half-float targets: Kailash's glow is kept in 8 bits")
                return GlowFormat.BYTES
            }
            val probe = target(1, 1, GlowFormat.HALF_FLOAT.internal, GlowFormat.HALF_FLOAT.type) ?: run {
                Log.w(TAG, "Half-float targets aren't complete: Kailash's glow is kept in 8 bits")
                return GlowFormat.BYTES
            }
            delete(probe)
            return GlowFormat.HALF_FLOAT
        }

        private fun target(w: Int, h: Int, internal: Int, type: Int): Target? {
            val width = max(w, 1)
            val height = max(h, 1)
            val texture = SkyContext.linearTexture()
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, width, height, 0, GLES30.GL_RGBA, type, null)
            val framebuffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
                GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
                return null
            }
            return Target(texture, framebuffer, width, height)
        }

        /**
         * A uniform's location in `program`; −1 (ignored when set) where the compiler kept no such uniform, as one a
         * program doesn't use. KailashUniformsTest checks the names against the shaders.
         */
        private fun location(program: Int, uniform: String): Int = GLES30.glGetUniformLocation(program, uniform)

        private fun delete(target: Target) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(target.framebuffer), 0)
            GLES30.glDeleteTextures(1, intArrayOf(target.texture), 0)
        }

        // ---- The storm atlas

        /**
         * How the storm atlas (kailash-storm.png, and its colour planes beside it) packed to `storm`'s numbers goes into
         * textures no larger than the GPU takes (`maxTextureSize`): scaled down, tile by tile, if it is larger, with one
         * scale for both planes so that their tiles keep the shapes the shader expects. The shader reads its tiles as
         * fractions of its size, so it samples a smaller atlas the same.
         */
        fun stormLayout(storm: KailashTuning.Storm, maxTextureSize: Int): StormAtlas.Layout {
            val (width, height) = storm.atlasSize
            val (chromaWidth, chromaHeight) = storm.chromaSize
            val scale = min(1.0, maxTextureSize.toDouble() / max(max(width, height), max(chromaWidth, chromaHeight)))
            fun scaled(tile: List<Int>) =
                if (scale >= 1.0) tile[0] to tile[1] else floor(tile[0] * scale).toInt() to floor(tile[1] * scale).toInt()
            val tile = scaled(storm.tile)
            val chromaTile = scaled(storm.chromaTile)
            return StormAtlas.Layout(
                StormAtlas.Plane(storm.columns, storm.rows, storm.tile[0] to storm.tile[1], tile),
                StormAtlas.Plane(2 * storm.columns, storm.rows, storm.chromaTile[0] to storm.chromaTile[1], chromaTile),
                storm.copy(tile = tile.toList(), chromaTile = chromaTile.toList()),
            )
        }

        /**
         * A plane's texture (GL_R8, linear, clamped), its storage made and its texels still to come (`uploadBand`), on
         * the GL thread; null, with its GL error in the log, if the GPU can't hold it.
         */
        fun stormTexture(plane: StormAtlas.Plane): Int? {
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit             // an earlier frame's errors aren't its
            val name = SkyContext.linearTexture()
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_R8, plane.width, plane.height)
            val error = GLES30.glGetError()
            if (error == GLES30.GL_NO_ERROR) return name
            GLES30.glDeleteTextures(1, intArrayOf(name), 0)
            Log.w(TAG, "No storm texture of ${plane.width} × ${plane.height} (GL error $error)")
            return null
        }

        /** Deletes a plane's texture (`stormTexture`'s) that won't be part of an atlas, on the GL thread. */
        fun deleteStormTexture(texture: Int) = GLES30.glDeleteTextures(1, intArrayOf(texture), 0)

        /** Uploads band `band` (a row of tiles, `pixels` as `StormPlaneReader` gives it) into `texture`, on the GL thread. */
        fun uploadBand(texture: Int, plane: StormAtlas.Plane, band: Int, pixels: ByteBuffer) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, band * plane.tile.second, plane.width, plane.tile.second,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, (pixels as Buffer).position(0))
        }
    }
}
