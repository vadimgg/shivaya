package app.chant.aumnamahshivaya.ui.session

import android.content.res.AssetManager
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chant.aumnamahshivaya.animation.smoothstep
import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.chant.ChantTimeline
import app.chant.aumnamahshivaya.graphics.KindleRenderer
import app.chant.aumnamahshivaya.graphics.MantraAtlas
import app.chant.aumnamahshivaya.graphics.SkyView
import app.chant.aumnamahshivaya.playback.Playback
import app.chant.aumnamahshivaya.theme.InkPalette
import app.chant.aumnamahshivaya.theme.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shiva Shiva's lyrics, as iOS's ShivaLyrics: the sung "Shiva" in carved capitals over its Devanagari, gathering out of
 * its glow late in the vowel and rising as it fades, its baseline at 0.62 of the screen's height. In stillness the
 * word holds at a fixed position and brightness between audio cues. Drawn by Kindle's shivaLyric
 * (shivaLyric.frag) into a view of its own, at 30 frames a second while it plays and the app is in front.
 */
@Composable
internal fun ShivaLyrics(timeline: ChantTimeline, playback: Playback, sample: () -> ShivaLyrics.Sample) {
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mask by produceState(ShivaLyrics.mask) {
        if (value == null) value = withContext(Dispatchers.Default) { ShivaLyrics.drawMask(resources) }
    }
    val currentSample by rememberUpdatedState(sample)
    // the band the slot rises through: from where it gathers (its rise's start) to where its longest word leaves it
    val lowest = remember(timeline) {
        val longest = timeline.shivaVoiceCues.maxOfOrNull { it.end - it.start } ?: 0.0
        ShivaLyrics.light(at = longest + ShivaLyrics.echoTime, cue = ChantTimeline.Span(0.0, longest)).offset
    }
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val image = mask ?: return@BoxWithConstraints
        val width = minOf(maxWidth, maxHeight * 0.62f)
        val scale = width.value / MantraAtlas.screenWidth.toFloat()          // dp a point
        val slotWidth = MantraAtlas.slotWidth.toFloat()
        val slotHeight = MantraAtlas.slotHeight.toFloat()
        val highest = ShivaLyrics.light(at = 0.0, cue = ChantTimeline.Span(0.0, 1.0)).offset
        // the slot's top at a rise of `offset` (pt): iOS's position, its middle at 0.62 of the height + (½ slot − baseline
        // + offset) × scale
        val bandTop = Stage.y(0.62, maxHeight) + ((lowest - MantraAtlas.baseline) * scale).toFloat().dp
        val bandHeight = ((slotHeight + highest - lowest) * scale).toFloat().dp
        AndroidView(
            factory = { context ->
                val app = context.applicationContext
                SkyView(context, lifecycle, SkyView.Opacity.TRANSLUCENT).apply {
                    frame = {
                        val now = currentSample()
                        val release = if (now.animated) ShivaLyrics.echoTime else 0.0
                        val cue = timeline.shivaWord(at = now.time, release = release)
                        if (cue == null) {
                            // nothing but the clear every frame starts from (SkyContext.present)
                            SkyView.Frame(ShivaLyrics.NoWord, ShivaLyrics.FRAMES_PER_SECOND) { _, _ -> SkyView.Drawn.DRAWN }
                        } else {
                            val level = if (now.animated) ShivaLyrics.light(at = now.time, cue = cue) else ShivaLyrics.held
                            val opacity = (1 - 0.92 * now.dim).toFloat()
                            SkyView.Frame(if (now.animated) null else opacity, ShivaLyrics.FRAMES_PER_SECOND) { w, h ->
                                val lyric = ShivaLyrics.made(app.assets, image) ?: return@Frame SkyView.Drawn.FAILED
                                // the slot's top in the view: its rise from the band's top, at the view's px a point
                                val pxPerPoint = w / slotWidth
                                val top = ((level.offset - lowest) * pxPerPoint).toFloat()
                                lyric.draw(w, h, level.ink, level.glow, level.maskEdge, level.offset, top, opacity)
                                SkyView.Drawn.DRAWN
                            }
                        }
                    }
                }
            },
            modifier = Modifier
                .offset(x = (maxWidth - (slotWidth * scale).dp) / 2, y = bandTop)
                .size((slotWidth * scale).dp, bandHeight),
            update = { it.playback = playback },
        )
    }
}

/** ShivaLyrics' timing, its masks and its layout (iOS: ShivaLyrics' statics); its GL drawing is KindleRenderer.Lyric. */
internal object ShivaLyrics {
    /** Where the chant is, and how dimmed the screen. */
    data class Sample(val time: Double, val dim: Double, val animated: Boolean)

    /** The light of a sung word: its print, its wider glow, its rise (pt) and the stage's soft edge (pt). */
    data class Level(val ink: Double, val glow: Double, val offset: Double, val maskEdge: Double)
    val held = Level(1.0, 1.0, 0.0, MantraAtlas.slotHeight.toDouble())

    /** The frame between words: nothing, the same every time (drawn once). */
    data object NoWord

    const val echoTime = 1.18
    const val FRAMES_PER_SECOND = 30
    private const val subline = 95.0
    private val palette = InkPalette.of(Chant.SHIVA_SHIVA)

    /** Peak late in the sung vowel. Let the print and its wider glow recede at different rates. */
    fun light(at: Double, cue: ChantTimeline.Span): Level {
        val start = cue.start
        val end = cue.end
        val peak = start + 0.62 * (end - start)
        val gather = smoothstep(start, peak, at)
        val ink = gather * (1 - smoothstep(peak, end + 0.92, at))
        val glow = gather * (1 - smoothstep(peak, end + echoTime, at))
        // Keep rising at the same slow pace while the brightness swells and releases.
        val age = (at - start).coerceIn(0.0, end + echoTime - start)
        return Level(ink, glow, 31 - 9.5 * age, 69 + 49 * gather)
    }

    /** The word's masks, drawn once for every session (iOS's ShivaLyrics.mask). */
    @Volatile
    var mask: MantraAtlas.GlowImage? = null
        private set

    fun drawMask(resources: android.content.res.Resources): MantraAtlas.GlowImage =
        mask ?: MantraAtlas.glowImage(resources, MantraAtlas.Word("SHIVA", "शिव"), subline).also { mask = it }

    /**
     * Kindle's shivaLyric over the word's masks, made once on the sky's GL thread the first time a word is drawn (on
     * that thread); null if its shader doesn't build.
     */
    fun made(assets: AssetManager, image: MantraAtlas.GlowImage): KindleRenderer.Lyric? =
        KindleRenderer.Lyric.made(assets, image, split = subline - 15, light = palette.light, accent = palette.accent)
}
