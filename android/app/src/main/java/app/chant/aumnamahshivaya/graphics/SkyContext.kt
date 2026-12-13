package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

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

    /** Whether the context has been made: not yet, made, or failed or lost (and the skies stay black). */
    private sealed interface State {
        data object NotYet : State
        /** `fullScreen`: the empty vertex array every full-screen pass draws its triangle with (`drawFullScreen`). */
        class Made(
            val display: EGLDisplay, val config: EGLConfig, val context: EGLContext, val idle: EGLSurface,
            val fullScreen: Int,
        ) : State
        data object Failed : State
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
    fun <T> submit(work: () -> T): Future<T> = workers.submit(Callable(work))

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
            State.Failed -> return null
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
     * from there.
     */
    fun present(surface: EGLSurface, width: Int, height: Int, draw: () -> SkyView.Drawn): SkyView.Drawn {
        val made = made() ?: return SkyView.Drawn.FAILED
        if (!EGL14.eglMakeCurrent(made.display, surface, surface, made.context)) return failed("eglMakeCurrent")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val drawn = draw()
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
            state = State.Failed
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

    /** Lets go of a sky's window surface. */
    fun release(surface: EGLSurface) {
        val made = made() ?: return
        EGL14.eglMakeCurrent(made.display, made.idle, made.idle, made.context)
        EGL14.eglDestroySurface(made.display, surface)
    }

    // ---- Textures

    /** A PNG from the assets, as its stored values (not premultiplied, not scaled); null if it's missing. Any thread. */
    fun decode(assets: AssetManager, name: String): Bitmap? {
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
    fun decodeAll(assets: AssetManager, names: List<String>): List<Bitmap>? {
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
    fun texture(bitmap: Bitmap, srgb: Boolean, mipmaps: Boolean): Int = texture(pixels(bitmap), srgb, mipmaps)

    /** A bitmap's RGBA8 values (ARGB_8888 as stored), its top row first, ready to upload; it is recycled. Any thread. */
    fun pixels(bitmap: Bitmap): Pixels {
        val rgba = ByteBuffer.allocateDirect(bitmap.byteCount).order(ByteOrder.nativeOrder())
        bitmap.copyPixelsToBuffer(rgba)
        rgba.rewind()
        val pixels = Pixels(rgba, bitmap.width, bitmap.height)
        bitmap.recycle()
        return pixels
    }

    /** An image's RGBA8 values, its top row first: what `texture` uploads. */
    class Pixels(val rgba: ByteBuffer, val width: Int, val height: Int)

    /**
     * RGBA8 values as a GL texture, as `texture(bitmap, …)` makes one: linear light with `srgb`, mipmapped with
     * `mipmaps`, clamped to its edge.
     */
    fun texture(pixels: Pixels, srgb: Boolean, mipmaps: Boolean): Int {
        val name = linearTexture(mipmaps = mipmaps)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, if (srgb) GLES30.GL_SRGB8_ALPHA8 else GLES30.GL_RGBA8,
            pixels.width, pixels.height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels.rgba)
        if (mipmaps) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        return name
    }

    /** Binds `texture` (GL_TEXTURE_2D) to texture unit `unit`, whose sampler a program points at it (SkyProgram.sampler). */
    fun bindTexture(unit: Int, texture: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
    }

    /**
     * A texture for a SurfaceTexture's frames (GL_TEXTURE_EXTERNAL_OES: a video decoder's, BlizzardPlayback), filtered
     * and clamped to its edge; null if there is no context.
     */
    fun externalTexture(): Int? {
        made() ?: return null
        return linearTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
    }

    /**
     * A new texture of `target` (GL_TEXTURE_2D, or a video's GL_TEXTURE_EXTERNAL_OES), bound, filtered linearly (between
     * its mipmap levels too, with `mipmaps`) and clamped to its edge; its image is the caller's to give.
     */
    fun linearTexture(target: Int = GLES30.GL_TEXTURE_2D, mipmaps: Boolean = false): Int {
        val name = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        GLES30.glBindTexture(target, name)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER,
            if (mipmaps) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return name
    }

    // ---- Shaders

    /**
     * A program of two shader files from the assets (android/app/src/main/shaders), each `#include "…"` line replaced by
     * that file's text; null, with the compiler's log, if it doesn't build.
     */
    fun program(assets: AssetManager, vertex: String, fragment: String): Int? =
        link(vertex, source(assets, vertex), fragment, source(assets, fragment))

    /**
     * The same program as a SkyProgram that knows its shaders' text, so its uniforms' names can be checked against it
     * in debuggable builds (SkyProgram.location).
     */
    fun skyProgram(assets: AssetManager, vertex: String, fragment: String): SkyProgram? {
        val vertexSource = source(assets, vertex)
        val fragmentSource = source(assets, fragment)
        val program = link(vertex, vertexSource, fragment, fragmentSource) ?: return null
        return SkyProgram(program, "$vertexSource\n$fragmentSource")
    }

    private fun link(vertex: String, vertexSource: String, fragment: String, fragmentSource: String): Int? {
        val vs = shader(GLES30.GL_VERTEX_SHADER, vertex, vertexSource) ?: return null
        val fs = shader(GLES30.GL_FRAGMENT_SHADER, fragment, fragmentSource) ?: return null
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        if (linked[0] == 0) {
            Log.e(TAG, "$vertex + $fragment don't link: ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            return null
        }
        return program
    }

    /** A shader file's text with its includes resolved (each file once). */
    private fun source(assets: AssetManager, name: String, included: MutableSet<String> = mutableSetOf()): String {
        included += name
        return assets.open(name).bufferedReader().use { it.readText() }.lines().joinToString("\n") { line ->
            val file = INCLUDE.matchEntire(line.trim())?.groupValues?.get(1) ?: return@joinToString line
            if (file in included) "" else source(assets, file, included)
        }
    }

    private val INCLUDE = Regex("#include\\s+\"([^\"]+)\"")

    private fun shader(kind: Int, name: String, source: String): Int? {
        val shader = GLES30.glCreateShader(kind)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "$name doesn't compile: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return null
        }
        return shader
    }
}

/**
 * A built program and its uniforms' locations by name ("u.w", "layer[0]", …): looked up by `get` the first time each is
 * set, or by `location` once, as the program is made, for a draw that keeps them (on the GL thread). One GL hasn't kept
 * (the shader doesn't use it) is −1, ignored. With its shaders' text (`source`, SkyContext.skyProgram), a debuggable
 * build checks each name `location` looks up against it.
 */
internal class SkyProgram(val name: Int, private val source: String? = null) {
    private val locations = HashMap<String, Int>()
    operator fun get(uniform: String): Int = locations.getOrPut(uniform) { GLES30.glGetUniformLocation(name, uniform) }

    /**
     * The uniform's location, looked up now. In a debuggable build, a name GL hasn't kept whose parts aren't in the
     * shaders' text at all (misspelt, rather than unused) throws, so the sky that asked for it fails at once.
     */
    fun location(uniform: String): Int {
        val location = GLES30.glGetUniformLocation(name, uniform)
        if (location == -1 && source != null && SkyContext.build == SkyContext.Build.DEBUGGABLE) {
            val missing = IDENTIFIER.findAll(uniform).map { it.value }
                .filterNot { Regex("\\b$it\\b").containsMatchIn(source) }.toList()
            check(missing.isEmpty()) { "The uniform $uniform isn't in its shaders (${missing.joinToString()})" }
        }
        return location
    }

    /** Points the sampler `sampler` at texture unit `unit`, once, with the program in use (SkyContext.bindTexture). */
    fun sampler(sampler: String, unit: Int) {
        GLES30.glUniform1i(location(sampler), unit)
    }

    /** Binds `texture` to texture unit `unit` and points the sampler `sampler` at it. */
    fun bind(sampler: String, unit: Int, texture: Int) {
        SkyContext.bindTexture(unit, texture)
        GLES30.glUniform1i(get(sampler), unit)
    }

    private companion object {
        val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
    }
}

/**
 * A uniform struct's float fields in a program (`prefix.field`, each named by one of `fields`, F's entries in order):
 * their locations looked up once, as the program is made, and their values set each frame, then uploaded together
 * with no allocation (on the GL thread).
 */
internal class UniformFields<F : Enum<F>>(program: SkyProgram, prefix: String, fields: List<F>) {
    private val locations = IntArray(fields.size) { program.location("$prefix.${fields[it].name}") }
    private val values = FloatArray(fields.size)

    operator fun set(field: F, value: Double) {
        values[field.ordinal] = value.toFloat()
    }

    /** Sets the fields' values in the program, which is in use. */
    fun upload() {
        for (i in locations.indices) GLES30.glUniform1f(locations[i], values[i])
    }
}

/**
 * Something made once on the sky's GL thread, the first time it is asked for (with the context current): kept once
 * made, and not tried again if it couldn't be. Its being settled can be awaited from any thread.
 */
internal class GlOnce<T : Any> {
    private sealed interface State<out T> {
        data object NotYet : State<Nothing>
        data object Preparing : State<Nothing>
        class Ready<T>(val value: T) : State<T>
        data object Failed : State<Nothing>

        /** Made, or couldn't be. */
        val isSettled: Boolean get() = this is Ready || this == Failed
    }

    private val states = MutableStateFlow<State<T>>(State.NotYet)

    private var state: State<T>
        get() = states.value
        set(value) {
            states.value = value
        }

    /** Returns once it has been made, or couldn't be (at once if it has). */
    suspend fun settled() {
        states.first { it.isSettled }
    }

    /** It, if it has been made. */
    val ready: T? get() = (state as? State.Ready)?.value

    /** What a frame drawn with it comes to while it isn't there: waiting while it is made, failed if it couldn't be. */
    val missing: SkyView.Drawn get() = if (state == State.Failed) SkyView.Drawn.FAILED else SkyView.Drawn.WAITING

    /** It, made with `make` the first time (on the GL thread); null if it couldn't be. */
    fun get(make: () -> T?): T? {
        when (val s = state) {
            is State.Ready -> return s.value
            State.Failed, State.Preparing -> return null
            State.NotYet -> Unit
        }
        val made = make()
        state = made?.let { State.Ready(it) } ?: State.Failed
        return made
    }

    /**
     * It, if it has been made (on the GL thread). The first time it is asked for, its work that needs no GL (`prepare`:
     * decoding, drawing) starts on a worker thread and null is returned; then `make` (uploading, building programs)
     * runs on the GL thread with what was prepared, so the GL thread draws the other skies meanwhile. Null until then,
     * and for good if either couldn't (anything thrown is logged). Once made, the log says how long it took (`name`
     * ready in n ms, n ms of them on the GL thread).
     */
    fun <P : Any> load(name: String, prepare: () -> P?, make: (P) -> T?): T? {
        when (val s = state) {
            is State.Ready -> return s.value
            State.Failed, State.Preparing -> return null
            State.NotYet -> Unit
        }
        state = State.Preparing
        val started = System.nanoTime()
        SkyContext.work {
            val prepared = attempt(name) { prepare() }
            SkyContext.run {
                val uploading = System.nanoTime()
                val made = prepared?.let { attempt(name) { if (SkyContext.prepare()) make(it) else null } }
                if (made != null) {
                    Log.i(SKY_LOG, "$name ready in ${(System.nanoTime() - started) / 1_000_000} ms " +
                        "(${(System.nanoTime() - uploading) / 1_000_000} ms on the GL thread)")
                }
                state = made?.let { State.Ready(it) } ?: State.Failed
            }
        }
        return null
    }

    private inline fun <R> attempt(name: String, work: () -> R?): R? = try {
        work()
    } catch (error: Throwable) {
        Log.e(SKY_LOG, "$name couldn't be made: its sky stays black", error)
        null
    }
}
