package app.chant.aumnamahshivaya.graphics

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi

/** The skies' log tag: the GL in use, each renderer and the storm atlas ready, frames shown (debug), and failures. */
internal const val SKY_LOG = "Sky"

/**
 * The one GL ES 3.0 context every sky draws with, and the thread it lives on (iOS: the single Metal device and the
 * renderers made on it): each sky's view gets a window surface on it, and its frames are drawn here, one at a time.
 * Everything but `run` is used on that thread only. If GL ES 3.0 can't be had, it says so in the log once, and the
 * skies stay black (as iOS's renderer is optional too).
 */
internal object SkyContext {
    private const val TAG = SKY_LOG

    private val thread = HandlerThread("Sky").apply { start() }
    private val handler = Handler(thread.looper)

    /** Threads for the skies' work that needs no GL (decoding, drawing), so the GL thread is never held up by it. */
    private val workers = Executors.newCachedThreadPool { task -> Thread(task, "Sky work").apply { isDaemon = true } }

    /**
     * Whether the context has been made: not yet, made, or failed or lost (and the skies stay black). A lost one keeps
     * the display, which the window surfaces made on it are still let go of.
     */
    private sealed interface State {
        data object NotYet : State
        /** `fullScreen`: the empty vertex array every full-screen pass draws its triangle with (`drawFullScreen`). */
        class Made(
            val display: EGLDisplay, val config: EGLConfig, val context: EGLContext, val idle: EGLSurface,
            val fullScreen: Int,
        ) : State
        data object Failed : State
        class Lost(val display: EGLDisplay) : State
    }

    private var state: State = State.NotYet

    /** The largest texture the GPU takes (px a side): GL_MAX_TEXTURE_SIZE, read once the context is made; 0 before. */
    var maxTextureSize = 0
        private set

    /** Runs `work` on the sky's thread, in order with every other sky's. */
    fun run(work: () -> Unit) {
        handler.post(work)
    }

    /** Runs `work` on a worker thread, off the GL thread: for what needs no GL, such as decoding and drawing. */
    fun work(work: () -> Unit) {
        workers.execute(work)
    }

    /** Runs `work` on a worker thread: its result to come, for a load on another worker to wait for. */
    internal fun <T> submit(work: () -> T): Future<T> = workers.submit(Callable(work))

    /**
     * `work`'s result, done on the sky's thread with the context current (null if there is none), waited for on a
     * worker thread (never the sky's own): one step of a load, so the skies draw between its steps.
     */
    fun <T : Any> step(work: () -> T?): T? {
        val task = FutureTask<T?>(Callable { if (prepare()) work() else null })
        handler.post(task)
        return task.get()
    }

    /**
     * `work`'s result, done on the sky's thread, awaited by a coroutine. If the caller is cancelled first, what `work`
     * makes is handed to `undo` on that thread instead (a texture it would otherwise leak).
     */
    @OptIn(ExperimentalCoroutinesApi::class)                     // getCompleted, on a result known to be complete
    suspend fun <T> call(undo: (T) -> Unit = {}, work: () -> T): T {
        val result = CompletableDeferred<T>()
        handler.post {
            try {
                val value = work()
                if (!result.complete(value)) undo(value)        // the caller has gone
            } catch (error: Throwable) {
                result.completeExceptionally(error)
            }
        }
        try {
            return result.await()
        } catch (cancelled: CancellationException) {
            // gone: whichever comes second, this or the GL thread's result, undoes what it made
            if (!result.completeExceptionally(cancelled)) {
                runCatching { result.getCompleted() }.onSuccess { value -> handler.post { undo(value) } }
            }
            throw cancelled
        }
    }

    /** The context, made the first time it is asked for, and current (on the sky's thread); null if it can't be had. */
    private fun made(): State.Made? {
        when (val s = state) {
            is State.Made -> return s
            State.Failed, is State.Lost -> return null
            State.NotYet -> Unit
        }
        val made = make()
        state = made ?: State.Failed
        return made
    }

    private fun make(): State.Made? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) {
            Log.e(TAG, "No EGL display: the skies stay black")
            return null
        }
        // RGBA8, as Metal's bgra8Unorm: the shaders encode sRGB and dither themselves
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val config = configs.takeIf {
            EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0
        }?.get(0)
        if (config == null) {
            Log.e(TAG, "No RGBA8 GL ES 3.0 configuration: the skies stay black")
            return null
        }
        val context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        // a surface to be current with while no sky's is (letting one go)
        val idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT || idle == EGL14.EGL_NO_SURFACE ||
            !EGL14.eglMakeCurrent(display, idle, idle, context)
        ) {
            Log.e(TAG, "No GL ES 3.0 context (EGL error ${EGL14.eglGetError()}): the skies stay black")
            return null
        }
        maxTextureSize = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0]
        Log.i(TAG, "GL: ${GLES30.glGetString(GLES30.GL_RENDERER)}, ${GLES30.glGetString(GLES30.GL_VERSION)}, " +
            "GL_MAX_TEXTURE_SIZE $maxTextureSize")
        val fullScreen = IntArray(1).also { GLES30.glGenVertexArrays(1, it, 0) }[0]
        return State.Made(display, config, context, idle, fullScreen)
    }

    /** A sky's window surface on a view's SurfaceTexture; null if there is no context or it can't be made. */
    fun surface(texture: SurfaceTexture): EGLSurface? {
        val made = made() ?: return null
        val surface = EGL14.eglCreateWindowSurface(made.display, made.config, texture, intArrayOf(EGL14.EGL_NONE), 0)
        if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
            Log.w(TAG, "No window surface (EGL error ${EGL14.eglGetError()})")
            return null
        }
        return surface
    }

    /** The GL errors already logged. */
    private val reported = mutableSetOf<Int>()

    /** Whether the app is a debuggable build, as its first sky's view finds it (SkyView). */
    enum class Build { DEBUGGABLE, RELEASE }

    /**
     * Debuggable builds check each frame for GL errors, and the uniforms' names against their shaders
     * (SkyProgram.location); release builds don't, so the GL thread never waits on the driver for them.
     */
    @Volatile
    var build = Build.RELEASE

    /**
     * Draws into `surface` (`width` × `height` px) with `draw` and shows it, if `draw` drew: what came of it
     * (SkyView.Drawn). Every sky, upload and GlOnce task shares this one context, so each frame starts from the same
     * state, set here and nowhere else: the surface's own framebuffer, the viewport its size, blending off, and cleared
     * to transparent black (which also spares tiled GPUs loading the last frame's tiles). A draw changes what it needs
     * from there. A draw that throws (a failed `updateTexImage`, say) is logged and its frame is failed, not shown.
     */
    fun present(surface: EGLSurface, width: Int, height: Int, draw: () -> SkyView.Drawn): SkyView.Drawn {
        val made = made() ?: return SkyView.Drawn.FAILED
        if (!EGL14.eglMakeCurrent(made.display, surface, surface, made.context)) return failed("eglMakeCurrent")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val drawn = try {
            draw()
        } catch (error: Exception) {
            // not shown (nothing is swapped); the next frame starts afresh from the state set above, and a sky that keeps
            // throwing is given up on after a few (FailedFrames)
            Log.e(TAG, "A sky's drawing threw: that frame is dropped", error)
            return SkyView.Drawn.FAILED
        }
        if (drawn != SkyView.Drawn.DRAWN) return drawn
        if (build == Build.DEBUGGABLE) {
            val error = GLES30.glGetError()
            // each kind of error once, so one that recurs every frame doesn't flood the log
            if (error != GLES30.GL_NO_ERROR && reported.add(error)) Log.w(TAG, "GL error $error while drawing")
        }
        return if (EGL14.eglSwapBuffers(made.display, surface)) SkyView.Drawn.DRAWN else failed("eglSwapBuffers")
    }

    /**
     * A frame that couldn't be shown (`call` failed). A lost context (the GPU reset, say) isn't made again: every
     * texture, program and video surface the skies hold would have to be made again with it, so it says so in the
     * log once and the skies stay black, as they do without GL ES 3.0.
     */
    private fun failed(call: String): SkyView.Drawn {
        val error = EGL14.eglGetError()
        if (error == EGL14.EGL_CONTEXT_LOST) {
            Log.e(TAG, "The GL context was lost ($call): the skies stay black")
            state = (state as? State.Made)?.let { State.Lost(it.display) } ?: State.Failed
        } else if (reported.add(error)) {
            Log.w(TAG, "$call failed (EGL error $error)")
        }
        return SkyView.Drawn.FAILED
    }

    /**
     * Draws the triangle that covers the whole viewport (its vertices come from gl_VertexID, so its vertex array is
     * empty, one for every pass) with the program in use, into the framebuffer bound: every full-screen pass's draw.
     */
    fun drawFullScreen() {
        val made = state as? State.Made ?: return
        GLES30.glBindVertexArray(made.fullScreen)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
    }

    /** Makes the context, if it isn't yet (on the sky's thread), so what it can do is known: whether it could be. */
    fun prepare(): Boolean = made() != null

    /**
     * Lets go of a sky's window surface, after the context is lost too: the display outlives the context, and a surface
     * still current is let go of first, or it would not be destroyed.
     */
    fun release(surface: EGLSurface) {
        when (val s = state) {
            is State.Made -> {
                EGL14.eglMakeCurrent(s.display, s.idle, s.idle, s.context)
                EGL14.eglDestroySurface(s.display, surface)
            }
            is State.Lost -> {
                if (EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW) == surface) {
                    EGL14.eglMakeCurrent(s.display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
                EGL14.eglDestroySurface(s.display, surface)
            }
            State.NotYet, State.Failed -> Unit                       // no display, so no surface was ever made
        }
    }
}
