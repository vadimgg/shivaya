package app.chant.aumnamahshivaya.graphics

import android.graphics.SurfaceTexture
import android.opengl.GLES30

/** The movie's frames as a GL texture (GL_TEXTURE_EXTERNAL_OES), made and used on the skies' GL thread only. */
internal class BlizzardFrames(val texture: Int, val surfaceTexture: SurfaceTexture) {
    /** SurfaceTexture's transform: the frame's coordinates to the texture's. */
    val transform = FloatArray(16)

    /** The number of the latest decoded frame available to the overlay. */
    @Volatile
    var serial = 0L
        private set

    private var latched = 0L

    init {
        surfaceTexture.setOnFrameAvailableListener { serial++ }
    }

    /** Whether its texture has been let go. */
    var state = State.MADE
        private set

    enum class State { MADE, RELEASED }

    /** Acquires a new frame with this texture's context current, reusing it while only the feather moves. */
    fun latch(serial: Long) {
        if (serial == latched) return
        surfaceTexture.updateTexImage()
        surfaceTexture.getTransformMatrix(transform)
        latched = serial
    }

    fun release() {
        if (state == State.RELEASED) return
        state = State.RELEASED
        surfaceTexture.release()
        GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
    }
}
