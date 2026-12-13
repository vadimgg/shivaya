package app.chant.aumnamahshivaya.graphics

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.theme.Stage

/**
 * A screen's sky: the painting, drawn each frame from the `KindleLight` that `light` returns (KindleRenderer.kt, the
 * shaders' Kindle.glsl), its foot at `Stage.kindleY` and the session's words at `Stage.sessionWordY`, as iOS's KindleSky.
 * `light` is asked for on the main thread, once a frame, while the sky plays (SkyView).
 */
@Composable
internal fun KindleSky(
    playback: Playback = Playback.PLAYING,
    resolution: SkyView.Resolution = SkyView.Resolution.NATIVE,
    maxFramesPerSecond: Int = 60,
    light: () -> KindleLight,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by rememberUpdatedState(light)
    AndroidView(
        factory = { context ->
            val app = context.applicationContext
            SkyView(context, lifecycle, resolution = resolution).apply {
                frame = {
                    val l = current()
                    SkyView.Frame(l.frameKey, minOf(l.framesPerSecond, maxFramesPerSecond)) { width, height ->
                        val renderer = KindleSkyRenderer.made(app) ?: return@Frame KindleSkyRenderer.missing
                        renderer.draw(l, width, height, Stage.kindleY, Stage.sessionWordY, resolution)
                        SkyView.Drawn.DRAWN
                    }
                }
                if (resolution == SkyView.Resolution.NATIVE) {
                    released = { KindleSkyRenderer.ready?.releasePainting() }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { it.playback = playback },
    )
}

internal object KindleSky {
    /**
     * Starts making the renderer ahead of its first frame (iOS: touching KindleSky.renderer off the main thread), so a
     * sky that comes in later (the rim under the start screen's snow) doesn't wait for its textures.
     */
    fun prepare(context: Context) {
        val app = context.applicationContext
        SkyContext.run { if (SkyContext.prepare()) KindleSkyRenderer.made(app) }
    }

}

/**
 * One renderer, its textures loaded once, for every screen's sky: the start, the session and the end (iOS's
 * KindleSky.renderer). Asked for on the sky's GL thread the first time a sky draws: its textures are decoded and its
 * words drawn off that thread, then uploaded on it; if it can't be made, the skies stay black. Used on that thread only.
 */
private object KindleSkyRenderer {
    private val renderer = GlOnce<KindleRenderer>()
    val ready get() = renderer.ready

    /** What a frame comes to while there is no renderer: waiting while it is made, failed if it couldn't be. */
    val missing: SkyView.Drawn get() = renderer.missing

    fun made(context: Context): KindleRenderer? = renderer.load(
        "Kindle's renderer",
        prepare = { KindleRenderer.prepare(context.assets, context.resources) },
        make = { parts -> KindleRenderer.create(context.assets, parts) },
    )
}
