package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TAG = SKY_LOG

// Image decoding and texture upload for the skies' context (SkyContext); read as `SkyContext.texture(…)` at the call.

/** A PNG from the assets, as its stored values (not premultiplied, not scaled); null if it's missing. Any thread. */
internal fun SkyContext.decode(assets: AssetManager, name: String): Bitmap? {
    val options = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inPremultiplied = false
        inScaled = false
    }
    return try {
        assets.open(name).use { BitmapFactory.decodeStream(it, null, options) }
    } catch (_: IOException) {
        null
    }
}

/**
 * PNGs from the assets (`names`), decoded at once on the workers and waited for (on a worker): all of them, in
 * order, or null if one is missing (logged by name, and those decoded recycled).
 */
internal fun SkyContext.decodeAll(assets: AssetManager, names: List<String>): List<Bitmap>? {
    val bitmaps = names.map { name -> submit { decode(assets, name) } }.map { it.get() }
    if (bitmaps.all { it != null }) return bitmaps.filterNotNull()
    for ((name, bitmap) in names.zip(bitmaps)) {
        if (bitmap == null) Log.e(TAG, "$name is missing") else bitmap.recycle()
    }
    return null
}

/**
 * A bitmap as a GL texture, which it recycles: its top row first, so its coordinates are Metal's (0 at the image's
 * top). With `srgb` its texels read as linear light (GL_SRGB8_ALPHA8, as iOS loads a texture with `.SRGB: true`),
 * otherwise as stored; with `mipmaps`, filtered between its levels. Clamped to its edge.
 */
internal fun SkyContext.texture(bitmap: Bitmap, srgb: Boolean, mipmaps: Boolean): Int = texture(pixels(bitmap), srgb, mipmaps)

/** A bitmap's RGBA8 values (ARGB_8888 as stored), its top row first, ready to upload; it is recycled. Any thread. */
internal fun SkyContext.pixels(bitmap: Bitmap): Pixels {
    val rgba = ByteBuffer.allocateDirect(bitmap.byteCount).order(ByteOrder.nativeOrder())
    bitmap.copyPixelsToBuffer(rgba)
    rgba.rewind()
    val pixels = Pixels(rgba, bitmap.width, bitmap.height)
    bitmap.recycle()
    return pixels
}

/** An image's RGBA8 values, its top row first: what `SkyContext.texture` uploads. */
internal class Pixels(val rgba: ByteBuffer, val width: Int, val height: Int)

/**
 * RGBA8 values as a GL texture, as `texture(bitmap, …)` makes one: linear light with `srgb`, mipmapped with
 * `mipmaps`, clamped to its edge.
 */
internal fun SkyContext.texture(pixels: Pixels, srgb: Boolean, mipmaps: Boolean): Int {
    val name = linearTexture(mipmaps = mipmaps)
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
    GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, if (srgb) GLES30.GL_SRGB8_ALPHA8 else GLES30.GL_RGBA8,
        pixels.width, pixels.height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels.rgba)
    if (mipmaps) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    return name
}

/** Binds `texture` (GL_TEXTURE_2D) to texture unit `unit`, whose sampler a program points at it (SkyProgram.sampler). */
internal fun SkyContext.bindTexture(unit: Int, texture: Int) {
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
}

/**
 * A texture for a SurfaceTexture's frames (GL_TEXTURE_EXTERNAL_OES: a video decoder's, BlizzardPlayback), filtered
 * and clamped to its edge; null if there is no context.
 */
internal fun SkyContext.externalTexture(): Int? {
    if (!prepare()) return null
    return linearTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
}

/**
 * A new texture of `target` (GL_TEXTURE_2D, or a video's GL_TEXTURE_EXTERNAL_OES), bound, filtered linearly (between
 * its mipmap levels too, with `mipmaps`) and clamped to its edge; its image is the caller's to give.
 */
internal fun SkyContext.linearTexture(target: Int = GLES30.GL_TEXTURE_2D, mipmaps: Boolean = false): Int {
    val name = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
    GLES30.glBindTexture(target, name)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER,
        if (mipmaps) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
    GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    return name
}
