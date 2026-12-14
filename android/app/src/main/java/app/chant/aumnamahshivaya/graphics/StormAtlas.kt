package app.chant.aumnamahshivaya.graphics

import android.opengl.GLES30
import android.util.Log
import java.nio.Buffer
import java.nio.ByteBuffer
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The baked storm clip's planes, packed to `storm`'s numbers (KailashTuning), as GL textures (GL_R8). Let go on the
 * GL thread (`release`); a renderer given one that has been let go draws as if it had none.
 */
internal class StormAtlas internal constructor(val blue: Int, val chroma: Int?, val storm: KailashTuning.Storm) {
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

    companion object {
        private const val TAG = SKY_LOG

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
