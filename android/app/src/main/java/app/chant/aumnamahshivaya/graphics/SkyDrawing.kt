package app.chant.aumnamahshivaya.graphics

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicReference
import android.view.Choreographer
import android.view.TextureView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import app.chant.aumnamahshivaya.animation.FramePacer
import app.chant.aumnamahshivaya.playback.Playback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Skips frames that would show what is already on screen. A frame is drawn when its key differs from the last one
 * drawn, or when it has none (every frame differs); the key counts as drawn only once its frame has been sent, and is
 * forgotten when the drawable changes or the app comes back.
 */
internal class FrameSkip<Key> {
    private var drawn: Key? = null

    fun needsDrawing(key: Key?): Boolean = key == null || key != drawn

    fun drew(key: Key?) {
        drawn = key
    }

    fun forget() {
        drawn = null
    }
}

/**
 * Gives up on a sky that can't draw: after `most` frames in a row that failed (no context, no window surface, a renderer
 * that couldn't be made, nothing to draw), until it is forgotten (the surface, the playback or the app's being in front
 * changes). A frame that waits (a renderer still loading) neither counts nor clears the count.
 */
internal class FailedFrames(private val most: Int = 3) {
    private var failed = 0

    /** Whether it has given up. */
    val gaveUp: Boolean get() = failed >= most

    /** Follows what a frame came to; true if it gives up with it. */
    fun after(drawn: SkyView.Drawn): Boolean {
        val before = gaveUp
        failed = when (drawn) {
            SkyView.Drawn.DRAWN -> 0
            SkyView.Drawn.WAITING -> failed
            SkyView.Drawn.FAILED -> failed + 1
        }
        return gaveUp && !before
    }

    fun forget() {
        failed = 0
    }
}

/**
 * A sky's view (iOS: the MTKView a sky's UIViewRepresentable makes): a TextureView, so the screens can fade and layer it
 * like any view, whose frames the sky's GL thread draws (SkyContext). Paced as MTKView: on the display's frames, while
 * it is playing and the app is in front (resumed; iOS's AppActivity: nothing is drawn behind the lock screen or the app
 * switcher), at most `framesPerSecond` times a second, the frame's light is asked for on the main thread (`frame`) and
 * handed to the GL thread to draw and show; never queued: while the GL thread is still drawing, that display frame is
 * skipped. The GL thread never reads the screens' state. Opaque, or (`Opacity.TRANSLUCENT`, as an MTKView that isn't
 * opaque, its clear colour's alpha 0) showing what lies beneath it wherever its frames aren't: they are premultiplied.
 */
@SuppressLint("ViewConstructor")
internal class SkyView(
    context: Context,
    private val lifecycle: Lifecycle,
    opacity: Opacity = Opacity.OPAQUE,
    private val resolution: Resolution = Resolution.NATIVE,
) : TextureView(context), TextureView.SurfaceTextureListener, Choreographer.FrameCallback, DefaultLifecycleObserver {

    /**
     * One frame: what it shows (`key`, for FrameSkip; null when every frame differs), how often frames are wanted from
     * now, and its drawing on the GL thread into `width` × `height` px (what came of it).
     */
    class Frame(val key: Any?, val framesPerSecond: Int, val draw: (width: Int, height: Int) -> Drawn)

    /**
     * What a frame's drawing came to: drawn; waiting (what it draws with is still being made: asked again on the next
     * frame); or failed (no context or surface, a renderer that couldn't be made: a few in a row, and the view stops
     * asking until its surface or playback changes, FailedFrames).
     */
    enum class Drawn { DRAWN, WAITING, FAILED }

    /** Whether what lies beneath the view shows through it. */
    enum class Opacity { OPAQUE, TRANSLUCENT }

    /** The sky's buffer can be smaller than its view when the view contains artwork alone. */
    enum class Resolution(val scale: Float, val maxHeight: Int = Int.MAX_VALUE) {
        NATIVE(1f),
        ARTWORK(2f / 3f),
        ARTWORK_1080(2f / 3f, maxHeight = 1080),
        ARTWORK_900(2f / 3f, maxHeight = 900),
        ARTWORK_720(2f / 3f, maxHeight = 720),
    }

    /** Whether the app is in front, as iOS's AppActivity follows it. */
    private enum class Activity { ACTIVE, INACTIVE }

    /** The view's surface: none yet (or gone), or ready at a size (px). */
    private sealed interface Surface {
        data object None : Surface
        data class Ready(val width: Int, val height: Int) : Surface
    }

    /** Whether a frame is being drawn on the GL thread (then the display's frames are skipped). */
    private enum class Drawing { IDLE, BUSY }
    private data class CompletedFrame(val generation: Int, val key: Any?, val result: Drawn)

    /** Whether a new surface's first frame is still owed: it holds nothing yet, so it is drawn even while paused. */
    private enum class FirstFrame { OWED, SHOWN }

    /** The frame for now: the sky's light, asked for on the main thread each time a frame is due. */
    var frame: (() -> Frame?)? = null

    /** Run on the GL thread once the view's surface is let go: for what its drawing kept at its size. */
    var released: (() -> Unit)? = null

    /**
     * Run on the main thread each time the view follows a change (the app coming back to the front, a new surface, a
     * pause), as iOS's sky coordinators' `apply()`: for a clock that must start again from the next frame.
     */
    var applied: (() -> Unit)? = null

    /** Paused when asked, and always while the app isn't in front. */
    var playback = Playback.PLAYING
        set(value) {
            if (field == value) return
            field = value
            apply()
        }

    private val main = Handler(Looper.getMainLooper())
    private var activity = Activity.INACTIVE
    private var surface: Surface = Surface.None
    private var drawing = Drawing.IDLE
    private val completedFrame = AtomicReference<CompletedFrame?>(null)
    private var firstFrame = FirstFrame.OWED
    private var frames = FrameSkip<Any>()
    private val failures = FailedFrames()
    private var framesPerSecond = 60
    private val pacing = FramePacer()
    /** Which surface a frame on its way belongs to: it counts as drawn only if the surface hasn't changed since. */
    private var generation = 0
    /** Whether a frame callback is posted. */
    private enum class Callback { POSTED, NONE }

    private var callback = Callback.NONE

    /** Debug: frames shown are counted in the log (`Sky`), to see them stop while paused or away. */
    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** The view's window surface on the sky's context: made, used and let go on the GL thread only. */
    private var glSurface: EGLSurface? = null

    init {
        surfaceTextureListener = this
        isOpaque = opacity == Opacity.OPAQUE
        if (debuggable) SkyContext.build = SkyContext.Build.DEBUGGABLE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycle.addObserver(this)
    }

    override fun onDetachedFromWindow() {
        lifecycle.removeObserver(this)
        activity = Activity.INACTIVE
        apply()
        super.onDetachedFromWindow()
    }

    override fun onResume(owner: LifecycleOwner) {
        activity = Activity.ACTIVE
        apply()
    }

    override fun onPause(owner: LifecycleOwner) {
        activity = Activity.INACTIVE
        apply()
    }

    /**
     * Follows what changed: frames are asked for only while there's a surface to show them, and forgotten, and a sky
     * that gave up tries again.
     */
    private fun apply() {
        frames.forget()
        failures.forget()
        pacing.forget()
        applied?.invoke()
        val wanted = surface is Surface.Ready && activity == Activity.ACTIVE &&
            (playback == Playback.PLAYING || firstFrame == FirstFrame.OWED)
        if (wanted && callback == Callback.NONE) {
            callback = Callback.POSTED
            Choreographer.getInstance().postFrameCallback(this)
        } else if (!wanted && callback == Callback.POSTED) {
            callback = Callback.NONE
            Choreographer.getInstance().removeFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        finishDrawing()
        callback = Callback.NONE
        val ready = surface as? Surface.Ready ?: return
        if (activity != Activity.ACTIVE || (playback == Playback.PAUSED && firstFrame == FirstFrame.SHOWN)) return
        if (failures.gaveUp) return
        callback = Callback.POSTED
        Choreographer.getInstance().postFrameCallback(this)
        if (drawing == Drawing.BUSY) return                                  // never queued: try the next one
        if (!pacing.isDue(frameTimeNanos, 1_000_000_000L / framesPerSecond)) return    // at the light's pace
        val next = frame?.invoke() ?: return failed(Drawn.FAILED)            // nothing to draw (a movie with no size)
        framesPerSecond = next.framesPerSecond
        // while what it shows hasn't changed (stillness between a word's changes and the rim's glows, the darkness
        // between recitations), the last frame simply stays
        if (!frames.needsDrawing(next.key)) return
        drawing = Drawing.BUSY
        val sent = generation
        SkyContext.run {
            val target = glSurface
            val drawn = if (target == null) {
                Drawn.FAILED
            } else {
                SkyContext.present(target, ready.width, ready.height) { next.draw(ready.width, ready.height) }
            }
            completedFrame.set(CompletedFrame(sent, next.key, drawn))
            main.post(::finishDrawing)
        }
    }

    /** Either the acknowledgement or the next display callback can consume the finished frame. */
    private fun finishDrawing() {
        val completed = completedFrame.getAndSet(null) ?: return
        drawing = Drawing.IDLE
        if (completed.generation != generation) return
        if (completed.result != Drawn.DRAWN) return failed(completed.result)
        failures.after(completed.result)
        frames.drew(completed.key)
        if (debuggable && ++shownFrames % 120 == 0L) Log.d(SKY_LOG, "frames shown: $shownFrames")
        if (firstFrame == FirstFrame.OWED) {
            firstFrame = FirstFrame.SHOWN
            shownFirstFrames.value += 1
            apply()
        }
    }

    /** A frame that wasn't shown: after a few failures in a row, no more frames are asked for until something changes. */
    private fun failed(drawn: Drawn) {
        if (!failures.after(drawn)) return
        if (callback == Callback.POSTED) {
            callback = Callback.NONE
            Choreographer.getInstance().removeFrameCallback(this)
        }
        Log.w(SKY_LOG, "A sky can't draw: no frames asked for until its surface or playback changes")
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val size = bufferSize(width, height)
        recreateSurface(texture, size)
        followSize(size)
    }

    /** A new size holds nothing yet: its first frame is always drawn. */
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        val size = bufferSize(width, height)
        if (resolution != Resolution.NATIVE) recreateSurface(texture, size)
        followSize(size)
    }

    private fun bufferSize(width: Int, height: Int): Surface.Ready {
        val scale = minOf(resolution.scale, resolution.maxHeight.toFloat() / height.coerceAtLeast(1))
        return Surface.Ready(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
        )
    }

    private fun recreateSurface(texture: SurfaceTexture, size: Surface.Ready) {
        SkyContext.run {
            glSurface?.let(SkyContext::release)
            // TextureView sets its default size on layout. Set the artwork size before creating its EGL surface.
            if (resolution != Resolution.NATIVE) texture.setDefaultBufferSize(size.width, size.height)
            glSurface = SkyContext.surface(texture)
        }
    }

    private fun followSize(size: Surface.Ready) {
        generation += 1
        surface = size
        firstFrame = FirstFrame.OWED
        apply()
    }

    /** The surface goes: the GL thread lets go of it, then of the texture (so it is never drawn into once gone). */
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        generation += 1
        surface = Surface.None
        apply()
        val released = released
        SkyContext.run {
            glSurface?.let(SkyContext::release)
            glSurface = null
            texture.release()
            released?.invoke()
        }
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    companion object {
        /** Debug: how many frames every sky has shown. */
        private var shownFrames = 0L

        private val shownFirstFrames = MutableStateFlow(0)

        /**
         * How many first frames the skies have shown, each on a new surface (a new window's included), since the app
         * started: a splash reads it as it shows and stays until it grows, so it waits for its own window's sky
         * (Opening), on a warm start too.
         */
        val firstFrames: StateFlow<Int> = shownFirstFrames.asStateFlow()
    }
}
