package app.chant.aumnamahshivaya.graphics

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.theme.Stage

/**
 * A screen's sky: the painting, drawn each frame from the `KindleLight` that `light` returns (KindleRenderer.kt, the
 * shaders' Kindle.glsl), its foot at `Stage.kindleY`, as iOS's KindleSky.
 * `light` is asked for on the main thread, once a frame, while the sky plays (SkyView).
 */
@Composable
internal fun KindleSky(
    playback: Playback = Playback.PLAYING,
    resolution: SkyView.Resolution = SkyView.Resolution.ARTWORK_1080,
    maxFramesPerSecond: Int = 60,
    light: () -> KindleLight,
) {
    SkyViewHost(playback, modifier = Modifier.fillMaxSize(), resolution = resolution) { app ->
        val l = light()
        SkyView.Frame(l.frameKey, minOf(l.framesPerSecond, maxFramesPerSecond)) { width, height ->
            val renderer = Skies.loadKindle(app) ?: return@Frame Skies.kindle.missing
            renderer.draw(l, width, height, Stage.kindleY)
            SkyView.Drawn.DRAWN
        }
    }
}
