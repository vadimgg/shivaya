package app.chant.aumnamahshivaya.ui.setup

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import app.chant.aumnamahshivaya.animation.easeInOut
import app.chant.aumnamahshivaya.animation.frameSeconds
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.Playback
import app.chant.aumnamahshivaya.graphics.AumTuning
import app.chant.aumnamahshivaya.graphics.BlizzardPlayback
import app.chant.aumnamahshivaya.graphics.BlizzardWeather
import app.chant.aumnamahshivaya.graphics.KailashLight
import app.chant.aumnamahshivaya.graphics.KindleLight
import app.chant.aumnamahshivaya.graphics.KindlePlacement
import app.chant.aumnamahshivaya.graphics.KindleSky
import app.chant.aumnamahshivaya.graphics.MeditationSky
import app.chant.aumnamahshivaya.graphics.ShivaBackdrop
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.graphics.liveBlizzardBackdropOpacity
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.LocalInk
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.ui.setup.change.ChantChange
import app.chant.aumnamahshivaya.ui.setup.change.ChantSwitch
import app.chant.aumnamahshivaya.ui.setup.change.snowBackdropReveal
import kotlinx.coroutines.delay

/** Where the change's wave starts (fractions of the screen): where Aum's drop lands on the stone. */
internal fun waveOrigin(aum: AumTuning, screen: Size): Offset {
    if (screen.width <= 0 || screen.height <= 0) return Offset(0.5f, 0.5f)
    val hit = KindlePlacement.dropImpact(aum, screen.width.toDouble(), screen.height.toDouble(), Stage.kindleY)
    return Offset(hit.x / screen.width, hit.y / screen.height)
}

/**
 * The pictures drawn, each a chant's (`Picture`): the chant's (`chant`, the start screen's, as SetupScreen has it), or
 * both while one gives way to the other (ChantSwitch's `pictures`), Aum's showing through the snow as it thickens when
 * the snow carries the change (`snowBackdropReveal`). `dropTop` gives where Aum's drops gather (image px).
 */
@Composable
internal fun Backdrop(
    change: ChantSwitch, chant: Chant, aum: AumTuning, screen: Size, origin: Offset, playback: Playback,
    warmCrown: Boolean, dropTop: () -> Double,
) {
    val snow = change.blizzard.takeIf { change.isSnowing }
    val frame = frameTime(paused = snow == null, minimumInterval = 1.0 / BlizzardWeather.FRAMES_PER_SECOND)
    val aumReveal by remember(snow, frame) {
        derivedStateOf {
            frame.value
            if (snow != null) snowBackdropReveal(snow.elapsed) else 1f
        }
    }
    val holdRim by remember(snow, frame) {
        derivedStateOf {
            frame.value
            snow?.clip == BlizzardPlayback.Clip.BAKED && snow.hasBakedFrame && snow.elapsed < 2.64
        }
    }
    val warming = warmCrown && !change.isActive && chant == Chant.AUM_NAMAH_SHIVAYA
    // Hold Aum's surface between switches so the snow reveal can reuse it immediately.
    val keepAum = !change.isActive && chant == Chant.SHIVA_SHIVA
    val pictures = when {
        warming -> listOf(Chant.AUM_NAMAH_SHIVAYA, Chant.SHIVA_SHIVA)
        keepAum -> listOf(Chant.SHIVA_SHIVA, Chant.AUM_NAMAH_SHIVAYA)
        // both, while one gives way to the other (read from the change alone: no chant of its own then)
        change.isActive -> change.pictures
        else -> listOf(chant)
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            frame.value
            alpha = if (snow?.hasBakedFrame == true) liveBlizzardBackdropOpacity(snow.elapsed) else 1f
        }.background(Color.Black),
    ) {
        for (picture in pictures) key(picture) {
            val preparing = warming && picture == Chant.SHIVA_SHIVA
            val hidden = preparing || (keepAum && picture == Chant.AUM_NAMAH_SHIVAYA)
            val mask = when {
                hidden -> Modifier.graphicsLayer { alpha = 0f }
                snow == null -> Modifier
                else -> Modifier.graphicsLayer {
                    // Once Aum is opaque, Kailash can stay mounted but invisible.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = when (picture) {
                        Chant.AUM_NAMAH_SHIVAYA -> aumReveal
                        Chant.SHIVA_SHIVA -> if (aumReveal >= 1f) 0f else 1f
                    }
                }
            }
            Box(Modifier.fillMaxSize().then(mask)) {
                val picturePlayback = when {
                    hidden || (picture == Chant.AUM_NAMAH_SHIVAYA && holdRim) -> Playback.PAUSED
                    playback == Playback.PLAYING -> change.picturePlayback(picture)
                    else -> playback
                }
                Picture(picture, change, aum, screen, origin, picturePlayback, preparing, dropTop)
            }
        }
    }
}

/**
 * A chant's picture (iOS: SetupView's `picture`): Aum's resting rim and its drops (only the tapped one while it carries
 * the change), or Shiva's painting and its crown reveal. Each frame reads the start screen's clock as it is drawn.
 */
@Composable
private fun Picture(
    chant: Chant, change: ChantSwitch, aum: AumTuning, screen: Size, origin: Offset, playback: Playback, preparing: Boolean,
    dropTop: () -> Double,
) {
    when (chant) {
        Chant.AUM_NAMAH_SHIVAYA -> KindleSky(
            playback, resolution = SkyView.Resolution.ARTWORK_1080,
            maxFramesPerSecond = if (change.isActive) 30 else 60,
        ) {
            KindleLight.resting(
                aum.timings, frameSeconds() - change.restingSince, dropTop = dropTop(), only = change.tappedDrop,
            )
        }
        Chant.SHIVA_SHIVA -> ShivaBackdrop(playback = playback, resolution = SkyView.Resolution.ARTWORK_900) {
            val now = frameSeconds()
            val since = if (preparing) 0.0 else change.crownRevealAt?.let { now - it }
            val reveal = since?.let {
                ChantChange(since = it, size = screen, origin = origin, effect = ChantChange.Effect.CROWN).kailashReveal
            }
            MeditationSky.State(light = KailashLight.startScreen.copy(gust = change.gustAge(now)), reveal = reveal)
        }
    }
}

/** The lettering's tones easing to `chant`'s over `seconds` (iOS: the ink, animated as ChantSwitch's tone changes). */
@Composable
internal fun animateInk(chant: Chant, seconds: Double): State<InkPalette> {
    val mix = animateFloatAsState(
        if (chant == Chant.SHIVA_SHIVA) 1f else 0f, easeInOut(seconds), label = "ink",
    )
    return remember(mix) {
        val aum = InkPalette.of(Chant.AUM_NAMAH_SHIVAYA)
        val shiva = InkPalette.of(Chant.SHIVA_SHIVA)
        derivedStateOf {
            val fraction = mix.value
            when (fraction) {
                0f -> aum
                1f -> shiva
                else -> InkPalette(
                    lerp(aum.accent, shiva.accent, fraction),
                    lerp(aum.light, shiva.light, fraction),
                    lerp(aum.glint, shiva.glint, fraction),
                    lerp(aum.ring, shiva.ring, fraction),
                )
            }
        }
    }
}

/** Only Begin and the footer follow the interpolated palette. The backdrops and already-colored titles stay out of it. */
@Composable
internal fun WithAnimatedInk(ink: State<InkPalette>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInk provides ink.value, content = content)
}

/** How a control's words change as the wave reaches it (`atY`, a fraction of the screen): they cross over in its light. */
internal fun changing(atY: Double, wave: ChantChange): FiniteAnimationSpec<Float> {
    val pace = wave.effect.titlePace
    val offset = wave.arrival(atY) - wave.effect.titleDelay
    return easeInOut(1.1 * pace, delay = maxOf(offset - 0.3 * pace, 0.0))
}
