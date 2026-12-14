package app.chant.aumnamahshivaya.graphics

import android.content.Context
import android.content.res.AssetManager
import app.chant.aumnamahshivaya.chant.Chant

/**
 * What the skies make once for the whole process, each a GlOnce on the sky's GL thread: Aum's painting (iOS's
 * KindleSky.renderer), Kailash's (MeditationSky.renderer), Shiva's sung word and the blizzard's program. Every screen's
 * sky draws with the same ones, so their textures and programs are made once.
 */
internal object Skies {
    val kindle = GlOnce<KindleRenderer>()
    val kailash = GlOnce<KailashRenderer>()
    val lyric = GlOnce<ShivaLyricRenderer>()
    val blizzard = GlOnce<BlizzardOverlay.Program>()

    /**
     * Aum's renderer, asked for on the sky's GL thread the first time a sky draws: its textures are decoded and its
     * words drawn off that thread, then uploaded on it; if it can't be made, the skies stay black. Used on that thread only.
     */
    fun loadKindle(context: Context): KindleRenderer? = kindle.load(
        "Kindle's renderer",
        prepare = { KindleRenderer.prepare(context.assets) },
        make = { parts -> KindleRenderer.create(context.assets, parts) },
        discard = { parts -> parts.release() },
    )

    /**
     * Kailash's renderer, asked for on the sky's GL thread the first time a sky draws: its layers are decoded off that
     * thread, then uploaded on it; if it can't be made, Kailash's skies stay black. Used on that thread only.
     */
    fun loadKailash(assets: AssetManager): KailashRenderer? = kailash.load(
        "Kailash's renderer",
        prepare = { KailashRenderer.prepare(assets) },
        make = { parts -> KailashRenderer.create(assets, parts) },
        discard = { parts -> parts.release() },
    )

    /**
     * Starts making the renderer of the painting `chant` shows (Aum Namah Shivaya's Kindle, Shiva Shiva's Kailash)
     * ahead of its first frame (iOS: touching its renderer off the main thread), so a sky that comes in later (the
     * painting a chant change reveals) doesn't wait for its textures.
     */
    fun prepare(chant: Chant, context: Context) {
        val app = context.applicationContext
        SkyContext.run {
            if (SkyContext.prepare()) {
                when (chant) {
                    Chant.AUM_NAMAH_SHIVAYA -> loadKindle(app)
                    Chant.SHIVA_SHIVA -> loadKailash(app.assets)
                }
            }
        }
    }
}
