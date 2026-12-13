package app.chant.aumnamahshivaya.ui.settings

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a menu's choices open, as iOS's choiceOverlay places them. */
class ChoicePlacementTest {
    private val area = IntRect(0, 0, 1000, 2000)
    private val panel = IntSize(400, 600)

    private fun position(placement: ChoicePlacement) =
        placement.calculatePosition(IntRect.Zero, IntSize(1000, 2400), LayoutDirection.Ltr, panel)

    @Test
    fun withAsMuchRoomBelowTheyOpenDownFromTheRowsTopAtItsRight() {
        val placement = ChoicePlacement(IntRect(100, 400, 900, 500), area)
        assertEquals(ChoicePlacement.Direction.DOWN, placement.direction)
        assertEquals(IntOffset(500, 400), position(placement))
        assertEquals(800, placement.maxWidth)
        assertEquals("from the row's top to the area's foot", 1600, placement.maxHeight)
    }

    @Test
    fun withMoreRoomAboveTheyOpenUpFromTheRowsBottom() {
        val placement = ChoicePlacement(IntRect(100, 1500, 900, 1600), area)
        assertEquals(ChoicePlacement.Direction.UP, placement.direction)
        assertEquals(IntOffset(500, 1000), position(placement))
        assertEquals("from the area's top to the row's bottom", 1600, placement.maxHeight)
    }

    @Test
    fun evenRoomOpensDown() {
        assertEquals(ChoicePlacement.Direction.DOWN, ChoicePlacement(IntRect(0, 950, 1000, 1050), area).direction)
    }
}
