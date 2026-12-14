package app.chant.aumnamahshivaya.graphics

import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.chant.aumnamahshivaya.animation.smoothstep

/** A separate surface lets the compositor present the decoded frames independently of Compose. */
@Composable
internal fun BakedBlizzard(movie: BlizzardPlayback, modifier: Modifier) {
    AndroidExternalSurface(modifier) {
        onSurface { surface, _, _ ->
            movie.attachSurface(surface)
            surface.onDestroyed { movie.detachSurface(surface) }
        }
    }
}

/** The live artwork fades out over the start of the movie and back in over its tail. */
internal fun liveBlizzardBackdropOpacity(seconds: Double): Float =
    (1 - smoothstep(0.04, 0.40, seconds) * (1 - smoothstep(2.84, 3.24, seconds))).toFloat()
