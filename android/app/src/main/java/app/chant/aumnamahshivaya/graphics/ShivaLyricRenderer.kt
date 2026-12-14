package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.opengl.GLES30
import android.util.Log
import androidx.compose.ui.graphics.Color

private const val TAG = SKY_LOG

/**
 * Shiva Shiva's sung word: Kindle's shivaLyric (shivaLyric.frag, Kindle.metal's on iOS) over the word's masks, into
 * a view of its own (ShivaLyrics), with its slot's Devanagari line from `split` (pt) and its colours. Made once on
 * the sky's GL thread (`made`) and used there.
 */
internal class ShivaLyricRenderer private constructor(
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
        private val lyric = GlOnce<ShivaLyricRenderer>()

        /** The lyric's shader and masks, made once on the GL thread; null if the shader doesn't build. */
        fun made(
            assets: AssetManager, image: MantraAtlas.GlowImage, split: Double, light: Color, accent: Color,
        ): ShivaLyricRenderer? =
            lyric.get {
                val program = SkyContext.skyProgram(assets, "kindleVertex.vert", "shivaLyric.frag")
                if (program == null) Log.e(TAG, "shivaLyric doesn't build: Shiva's words aren't shown")
                program?.let {
                    val texture = SkyContext.texture(Pixels(image.rgba, image.width, image.height),
                        srgb = false, mipmaps = false)
                    ShivaLyricRenderer(it, texture, split.toFloat(), light, accent)
                }
            }
    }
}
