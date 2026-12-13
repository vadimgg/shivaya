package app.chant.aumnamahshivaya.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos

/**
 * Now on the display's frames' clock (System.nanoTime's), in seconds: the start screen's clock, the splash's handoff
 * and the end's resting sky.
 */
internal fun frameSeconds(): Double = System.nanoTime() / 1e9

/**
 * The display's frame time (System.nanoTime's clock, ns), renewed on each of its frames unless `paused`, and with a
 * `minimumInterval` (seconds), no more often than that, as iOS's `TimelineView(.animation(minimumInterval:paused:))`
 * redraws: what reads it is drawn again each time it is renewed.
 */
@Composable
internal fun frameTime(paused: Boolean = false, minimumInterval: Double? = null): State<Long> =
    produceState(System.nanoTime(), paused, minimumInterval) {
        if (paused) return@produceState
        val interval = minimumInterval?.let { (it * 1e9).toLong() } ?: 0L
        val pacer = FramePacer()
        while (true) withFrameNanos { if (pacer.isDue(it, interval)) value = it }
    }

/**
 * Takes the display's frames (60, 90, 120 or 144 Hz) at no more than one each `interval` (ns), against a running
 * deadline: each frame taken sets the next one an interval on from the last deadline rather than from itself, so 60 a
 * second on a 90 Hz display takes two frames of three (measured from the last frame, it would take every other one:
 * 45), and 30 on 60 Hz every other one. A frame a little early (FRAME_SLACK) is on time (the display's frames come at
 * their own rate); one more than an interval late (the app away, or a frame skipped while the GL thread was busy)
 * starts the count again. Used by `frameTime` and by each sky's view (SkyView, at its light's rate), on the main thread.
 */
internal class FramePacer {
    /** When the next frame is due (System.nanoTime's clock), or none before the first and after `forget`. */
    private var due: Long? = null

    /** Whether the frame at `now` is taken, at one each `interval` (ns); a frame taken moves the deadline on. */
    fun isDue(now: Long, interval: Long): Boolean {
        val deadline = due
        if (deadline != null && now < deadline - FRAME_SLACK) return false
        due = if (deadline == null || now - deadline >= interval) now + interval else deadline + interval
        return true
    }

    /** Starts again: the next frame is taken at once (the view followed a change). */
    fun forget() {
        due = null
    }

    private companion object {
        /** How early a frame may come and still count for its interval (ns): a quarter of a 60 Hz frame. */
        const val FRAME_SLACK = 4_000_000L
    }
}
