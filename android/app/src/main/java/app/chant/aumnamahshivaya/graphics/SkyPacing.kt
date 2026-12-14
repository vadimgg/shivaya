package app.chant.aumnamahshivaya.graphics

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
