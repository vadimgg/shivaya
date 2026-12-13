package app.chant.aumnamahshivaya.graphics

import org.junit.Assert.assertEquals
import org.junit.Test

/** The words' specks fall where iOS's do: the same SplitMix64 sequence, bit for bit. */
class MantraAtlasTest {
    @Test
    fun specksFollowIOSGenerator() {
        // the first values of iOS's SpeckRandom(seed: 108), printed by running the Swift generator
        val ios = listOf(
            0.8011771198383602, 0.7636055353368101, 0.10348502946221116, 0.9273777950893815, 0.004663714562549326,
            0.3159358043596898,
        )
        val rng = SpeckRandom(108u)
        for (expected in ios) assertEquals(expected, rng.next(), 0.0)
    }
}
