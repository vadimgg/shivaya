package app.chant.aumnamahshivaya.ui.session

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.KailashLight
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.ShivaBackdrop
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.session.ChantControls
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.SessionDisplay
import app.chant.aumnamahshivaya.session.SessionDisplay.Mode
import app.chant.aumnamahshivaya.theme.Tokens

/**
 * Aum Namah Shivaya's painting, its light following the voice; or Shiva Shiva's picture: Kailash beneath the Milky Way,
 * its storm following the chant, and with each "Shiva … Shiva" more of the sky about it; held still while paused and in
 * stillness; dimmed beneath a veil. While the visuals have been off from the start, each shows its opening picture.
 */
@Composable
internal fun Sky(run: ChantSession.Run, playback: Playback, mode: Mode, picture: SessionDisplay.Picture, controls: ChantControls) {
    when (run.chant) {
        Chant.AUM_NAMAH_SHIVAYA -> {
            val timings = AumTuning.current(LocalContext.current.assets)?.timings ?: return
            // Give the full painting a 33 ms frame budget, keeping the chant's clock independent of drawing.
            KindleSky(playback, resolution = SkyView.Resolution.ARTWORK_1080, maxFramesPerSecond = 30) {
                val t = controls.elapsed
                val display = controls.display(at = t)
                if (display.mode != Mode.VISUALS && display.stillness >= 1.0) {
                    return@KindleSky KindleLight.held(timings, run.timeline, t, display.dim).copy(words = KindleLight.noWords)
                }
                // the opening picture only once fully still: waking, it follows the chant
                val picture = if (display.picture == SessionDisplay.Picture.CHANT || display.stillness < 1) {
                    KindleLight.Picture.CHANT
                } else {
                    KindleLight.Picture.OPENING
                }
                val level = if (picture == KindleLight.Picture.CHANT && display.stillness < 1) controls.sampleLevel() else 0.0
                KindleLight(timings, run.timeline, t, level, quiet = display.stillness, dim = display.dim, picture = picture,
                    showWords = false)
            }
        }
        Chant.SHIVA_SHIVA -> {
            // read as the veil is drawn, so the dim fade composes nothing
            val veil = animateFloatAsState(
                if (mode == Mode.DIMMED) Tokens.Color.Veil.shivaDimmed.toFloat() else 0f,
                sessionFade(picture == SessionDisplay.Picture.CHANT, SessionDisplay.dimFade),
                label = "shivaVeil",
            )
            val opening = picture == SessionDisplay.Picture.OPENING
            ShivaBackdrop(
                { veil.value },
                framesPerSecond = if (mode == Mode.VISUALS) 60 else 30,
                storm = if (opening) ShivaBackdrop.Storm.PAINTED else ShivaBackdrop.Storm.BAKED,
                playback = if (opening) Playback.PAUSED else Playback.PLAYING,
                resolution = SkyView.Resolution.ARTWORK_1080,
            ) {
                val t = controls.elapsed
                val display = controls.display(at = t)
                val artworkTime = if (display.picture == SessionDisplay.Picture.OPENING) 0.0 else t
                val light = controls.kailash.value?.light(at = artworkTime, stormAmount = 1 - display.stillness)
                    ?: KailashLight()
                MeditationSky.State(life = if (playback == Playback.PAUSED) 0.0 else 1 - display.stillness, light = light)
            }
        }
    }
}
