package ir.metromax.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

/** Every connecting line has a visible sector, including the last one at the wraparound. */
class StationSectorsTest {
    @Test
    fun twoLinesSplitVertically() {
        assertEquals(90f, sectorStart(0, 2), 0f)
        assertEquals(270f, sectorStart(1, 2), 0f)
    }

    @Test
    fun fourLinesSplitAtCorners() {
        assertEquals(listOf(135f, 225f, 315f, 405f), (0..3).map { sectorStart(it, 4) })
    }

    @Test
    fun allSidesAreCoveredEqually() {
        for (n in 1..6) {
            for (i in 0 until n) assertEquals(
                360f / n,
                sectorStart(i + 1, n) - sectorStart(i, n),
                0.001f
            )
            assertEquals(360f, sectorStart(n, n) - sectorStart(0, n), 0.001f)
        }
    }
}
