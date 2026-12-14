package app.chant.aumnamahshivaya.ui.setup.counts

import androidx.compose.runtime.saveable.SaverScope
import app.chant.aumnamahshivaya.ui.setup.counts.CountDraft.Purpose
import org.junit.Assert.assertEquals
import org.junit.Test

/** The count panel kept through a recreation of the start screen (CountPanel.Saver). */
class CountPanelTest {
    private val scope = SaverScope { true }

    private fun kept(panel: CountPanel): CountPanel? {
        val saved = with(CountPanel.Saver) { scope.save(panel) } ?: return null
        return CountPanel.Saver.restore(saved)
    }

    @Test
    fun keptOpenOrClosed() {
        assertEquals(CountPanel.Closed, kept(CountPanel.Closed))
        assertEquals(CountPanel.Open, kept(CountPanel.Open))
        assertEquals("closing, its lines gone with the old screen", CountPanel.Closed, kept(CountPanel.Closing))
    }

    @Test
    fun keptWithItsDials() {
        val adding = CountPanel.Setting(CountDraft(from = 108, places = 4, purpose = Purpose.Adding).set(0, 2))
        assertEquals(adding, kept(adding))
        val changing = CountPanel.Setting(CountDraft(from = 21, places = 3, purpose = Purpose.Changing(21)))
        assertEquals(changing, kept(changing))
    }
}
