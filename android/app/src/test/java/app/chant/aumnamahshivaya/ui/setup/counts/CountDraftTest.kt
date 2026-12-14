package app.chant.aumnamahshivaya.ui.setup.counts

import app.chant.aumnamahshivaya.ui.setup.counts.CountDraft.Purpose
import org.junit.Assert.assertEquals
import org.junit.Test

/** As iOS's CountDraftTests. */
class CountDraftTest {
    @Test
    fun dialsForACount() {
        val draft = CountDraft(from = 108, places = 4, purpose = Purpose.Adding)
        assertEquals(listOf(0, 1, 0, 8), draft.digits)
        assertEquals(1, draft.lead)
        assertEquals(108, draft.value)
        assertEquals(1, draft.firstSignificant)
        assertEquals(Purpose.Adding, draft.purpose)
    }

    @Test
    fun allZeros() {
        val draft = CountDraft(from = 0, places = 3, purpose = Purpose.Changing(21))
        assertEquals(listOf(0, 0, 0), draft.digits)
        assertEquals("the last dial, when all are zeros", 2, draft.firstSignificant)
        assertEquals(Purpose.Changing(21), draft.purpose)
    }

    @Test
    fun moreDigitsThanPlaces() {
        val draft = CountDraft(from = 12_345, places = 4, purpose = Purpose.Adding)
        assertEquals(0, draft.lead)
        assertEquals(12_345, draft.value)
    }

    @Test
    fun setWrapsDigits() {
        var draft = CountDraft(from = 108, places = 4, purpose = Purpose.Adding)
        draft = draft.set(0, 12)
        assertEquals(2, draft.digits[0])
        draft = draft.set(3, -1)
        assertEquals(9, draft.digits[3])
        assertEquals(2109, draft.value)
        assertEquals(0, draft.firstSignificant)
    }

    @Test
    fun panelSteps() {
        val setting = CountPanel.Setting(CountDraft(from = 108, places = 4, purpose = Purpose.Adding))
        assertEquals("from the dials to the list", CountPanel.Open, setting.back())
        assertEquals("from the list to closing", CountPanel.Closing, CountPanel.Open.back())
        assertEquals(CountPanel.Closed, CountPanel.Closed.back())
        assertEquals(listOf(false, true, true, false), listOf(CountPanel.Closed, CountPanel.Open, setting, CountPanel.Closing).map { it.isShown })
    }
}
