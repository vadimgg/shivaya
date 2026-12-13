package app.chant.aumnamahshivaya.ui.session

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.chant.aumnamahshivaya.animation.frameTime
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.graphics.MantraAtlas
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.theme.Stage
import app.chant.aumnamahshivaya.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The current word and its matching Devanagari rise and fade together, independently of the artwork renderer. */
@Composable
internal fun AumLyrics(timeline: ChantTimeline, playback: Playback, sample: () -> LyricSample) {
    val resources = LocalResources.current
    val artwork by produceState(initialValue = emptyMap(), resources) {
        value = withContext(Dispatchers.Default) { MantraAtlas.aumArtwork(resources) }
    }
    val frame = frameTime(paused = playback == Playback.PAUSED, minimumInterval = 1.0 / 30)
    val current by rememberUpdatedState(sample)
    val cue by remember(timeline, frame) {
        derivedStateOf {
            frame.value
            aumLyric(timeline, current().time)
        }
    }
    val lyric = cue ?: return
    val bitmap = artwork[lyric.word] ?: return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        // iOS's Aum slot scales to the screen width, with the Roman lettering on the stage baseline.
        val scale = maxWidth.value / MantraAtlas.screenWidth.toFloat()
        val width = MantraAtlas.slotWidth.toFloat() * scale
        val height = MantraAtlas.slotHeight.toFloat() * scale
        val top = Stage.y(Stage.sessionWordY, maxHeight) - (MantraAtlas.baseline.toFloat() * scale).dp
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .offset(x = (maxWidth - width.dp) / 2, y = top)
                .size(width.dp, height.dp)
                .graphicsLayer {
                    frame.value
                    val now = current()
                    val progress = ((now.time - lyric.start) / (lyric.end - lyric.start)).coerceIn(0.0, 1.0)
                    val dimmed = 1 - 0.92 * now.dim
                    alpha = (dimmed * if (now.animated) lyric.opacity(now.time) else 1.0).toFloat()
                    val rise = Tokens.Mantra.riseFrom + (Tokens.Mantra.riseTo - Tokens.Mantra.riseFrom) * progress
                    translationY = if (now.animated) (rise * scale).dp.toPx() else 0f
                },
        )
    }
}

internal data class AumLyricCue(val word: MantraAtlas.Word, val start: Double, val end: Double) {
    fun opacity(at: Double): Double {
        val fadeIn = minOf(Tokens.Motion.Session.wordFadeIn, 0.45 * (end - start))
        val fadeOut = minOf(Tokens.Motion.Session.wordFadeOut, 0.45 * (end - start))
        return smoothstep(start, start + fadeIn, at) * (1 - smoothstep(end - fadeOut, end, at))
    }
}

internal fun aumLyric(timeline: ChantTimeline, at: Double): AumLyricCue? {
    val cycle = timeline.cycle(at) ?: return null
    return when {
        at < cycle.namah -> AumLyricCue(MantraAtlas.words[0], cycle.aum, cycle.namah)
        at < cycle.shivaya -> AumLyricCue(MantraAtlas.words[1], cycle.namah, cycle.shivaya)
        at < cycle.voiceEnd -> AumLyricCue(MantraAtlas.words[2], cycle.shivaya, cycle.voiceEnd)
        else -> null
    }
}
