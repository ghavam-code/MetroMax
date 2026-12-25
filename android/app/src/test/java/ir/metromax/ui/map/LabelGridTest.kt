package ir.metromax.ui.map

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelGridTest {
    @Test
    fun nearbyBoxesHitAndDistantBoxesDoNot() {
        val grid = LabelGrid(cell = 40f)
        grid.add(Rect(10f, 10f, 50f, 30f))
        assertTrue(grid.hits(Rect(40f, 12f, 80f, 28f), gap = 3f))
        assertFalse(grid.hits(Rect(200f, 200f, 240f, 220f), gap = 3f))
    }

    @Test
    fun gapCountsAsAHit() {
        val grid = LabelGrid()
        grid.add(Rect(0f, 0f, 20f, 20f))
        assertTrue(grid.hits(Rect(22f, 0f, 40f, 20f), gap = 3f))
        assertFalse(grid.hits(Rect(24f, 0f, 40f, 20f), gap = 3f))
    }
}
