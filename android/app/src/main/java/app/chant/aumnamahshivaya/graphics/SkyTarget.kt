package app.chant.aumnamahshivaya.graphics

import android.opengl.GLES30

/** A framebuffer and its color textures, owned by the shared GL thread. */
internal class SkyTarget private constructor(
    val texture: Int,
    val displayTexture: Int,
    val framebuffer: Int,
    val width: Int,
    val height: Int,
) {
    val texelX = 1f / width
    val texelY = 1f / height

    fun begin() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        val attachments = if (displayTexture == 0) COLOR else COLOR_AND_DISPLAY
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, attachments.size, attachments, 0)
        GLES30.glViewport(0, 0, width, height)
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
        val textures = if (displayTexture == 0) intArrayOf(texture) else intArrayOf(texture, displayTexture)
        GLES30.glDeleteTextures(textures.size, textures, 0)
    }

    companion object {
        private val COLOR = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
        private val COLOR_AND_DISPLAY = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_COLOR_ATTACHMENT1)

        fun create(w: Int, h: Int, internal: Int, type: Int, withDisplayColor: Boolean = false): SkyTarget? {
            val width = w.coerceAtLeast(1)
            val height = h.coerceAtLeast(1)
            val texture = SkyContext.linearTexture()
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, width, height, 0, GLES30.GL_RGBA, type, null)
            val displayTexture = if (withDisplayColor) {
                SkyContext.linearTexture().also {
                    GLES30.glTexImage2D(
                        GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, width, height, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null,
                    )
                }
            } else 0
            val framebuffer = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)
            if (displayTexture != 0) {
                GLES30.glFramebufferTexture2D(
                    GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT1, GLES30.GL_TEXTURE_2D, displayTexture, 0,
                )
                GLES30.glDrawBuffers(COLOR_AND_DISPLAY.size, COLOR_AND_DISPLAY, 0)
            }
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            val target = SkyTarget(texture, displayTexture, framebuffer, width, height)
            if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) return target
            target.release()
            return null
        }

        fun supportsHalfFloat(): Boolean {
            val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
            return "GL_EXT_color_buffer_half_float" in extensions || "GL_EXT_color_buffer_float" in extensions
        }
    }
}
