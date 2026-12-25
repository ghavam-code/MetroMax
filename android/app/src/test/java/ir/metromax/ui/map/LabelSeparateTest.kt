package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelSeparateTest {
    private val clip = Rect(0f, 0f, 400f, 800f)
    private val plate = Rect(0f, 0f, 80f, 24f)

    @Test
    fun overlappingLowPriorityNameMovesOrHides() {
        val high = label(priority = 5, origin = Offset(40f, 40f), station = Offset(40f, 52f))
        val low = label(priority = 1, origin = Offset(50f, 44f), station = Offset(90f, 56f))
        LabelSeparate.separate(mutableListOf(high, low), clip, emptyList())
        assertFalse(high.hidden)
        if (!low.hidden) assertFalse(high.box().overlaps(low.box()))
    }

    @Test
    fun selectedNameStaysEvenWhenCrowded() {
        val selected = label(priority = 4, origin = Offset(40f, 40f), station = Offset(40f, 52f))
        val other = label(priority = 4, origin = Offset(42f, 42f), station = Offset(50f, 54f))
        LabelSeparate.separate(mutableListOf(selected, other), clip, emptyList())
        assertFalse(selected.hidden)
        assertFalse(other.hidden)
    }

    @Test
    fun nameOverTheZoomRailMovesAway() {
        val rail = Rect(0f, 640f, 68f, 800f)
        val name = label(priority = 2, origin = Offset(4f, 700f), station = Offset(20f, 712f))
        LabelSeparate.separate(mutableListOf(name), clip, listOf(rail))
        assertFalse(name.hidden)
        assertFalse(name.box().overlaps(rail))
    }

    @Test
    fun nameOverTheGpsHaloMovesAway() {
        val halo = markHaloBox(Offset(200f, 400f), 36f)
        val name = label(priority = 2, origin = Offset(170f, 388f), station = Offset(200f, 400f))
        LabelSeparate.separate(mutableListOf(name), clip, listOf(halo))
        assertFalse(name.hidden)
        assertFalse(name.box().overlaps(halo))
    }

    @Test
    fun namesAlreadyApartStayPut() {
        val first = label(priority = 2, origin = Offset(20f, 20f), station = Offset(20f, 32f))
        val second = label(priority = 1, origin = Offset(200f, 200f), station = Offset(200f, 212f))
        val firstOrigin = first.origin
        val secondOrigin = second.origin
        LabelSeparate.separate(mutableListOf(first, second), clip, emptyList())
        assertTrue(first.origin == firstOrigin)
        assertTrue(second.origin == secondOrigin)
        assertFalse(first.hidden)
        assertFalse(second.hidden)
    }

    @Test
    fun leftoverOverlapHidesTheLowerName() {
        val high = label(priority = 5, origin = Offset(40f, 40f), station = Offset(40f, 52f))
        val low = label(priority = 1, origin = Offset(40f, 40f), station = Offset(40f, 52f))
        low.origin = high.origin
        LabelSeparate.separate(mutableListOf(high, low), clip, listOf(Rect(0f, 0f, 400f, 800f)))
        assertFalse(high.hidden)
        assertTrue(low.hidden)
    }

    @Test
    fun rtlReserveSitsOnTheRight() {
        val ltr = controlRailBounds(400f, 800f, 48f, 160f, 10f, rtl = false)
        val rtl = controlRailBounds(400f, 800f, 48f, 160f, 10f, rtl = true)
        assertTrue(ltr.left == 10f)
        assertTrue(rtl.right == 390f)
        assertTrue(ltr.bottom == 790f && rtl.bottom == 790f)
        assertTrue(rtl.left > ltr.right)
    }

    private fun label(priority: Int, origin: Offset, station: Offset) =
        SeparateLabel(priority, origin, 0f, plate, 1f, station)
}
