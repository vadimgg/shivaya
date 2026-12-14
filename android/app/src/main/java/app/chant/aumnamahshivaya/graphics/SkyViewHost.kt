package app.chant.aumnamahshivaya.graphics

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chant.aumnamahshivaya.chant.Playback

/**
 * A sky's SkyView in the composition (iOS: the UIViewRepresentable around an MTKView): made once, following the
 * lifecycle, and kept at `playback`. `frame` is asked for on the main thread, each time a frame is due, with the
 * application's context (for what the frame draws with); it is read as it is at that moment, so what it captures needn't
 * be state of its own. `released` and `applied` are set once, as the view is made (SkyView.released, SkyView.applied).
 */
@Composable
internal fun SkyViewHost(
    playback: Playback,
    modifier: Modifier = Modifier.fillMaxSize(),
    opacity: SkyView.Opacity = SkyView.Opacity.OPAQUE,
    resolution: SkyView.Resolution = SkyView.Resolution.NATIVE,
    released: (() -> Unit)? = null,
    applied: (() -> Unit)? = null,
    frame: (app: Context) -> SkyView.Frame?,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentFrame by rememberUpdatedState(frame)
    AndroidView(
        factory = { context ->
            val app = context.applicationContext
            SkyView(context, lifecycle, opacity, resolution).apply {
                this.frame = { currentFrame(app) }
                this.released = released
                this.applied = applied
            }
        },
        modifier = modifier,
        update = { it.playback = playback },
    )
}
