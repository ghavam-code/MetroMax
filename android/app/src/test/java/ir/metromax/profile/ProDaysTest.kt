package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProDaysTest {
    private val day = 24L * 3600 * 1000

    @Test
    fun partOfADayCountsAsADay() {
        assertEquals(14, ProDays.left(14 * day, 0))
        assertEquals(14, ProDays.left(13 * day + 1, 0))
        assertEquals(1, ProDays.left(1, 0))
    }

    @Test
    fun nothingOnceEnded() {
        assertEquals(0, ProDays.left(5, 5))
        assertEquals(0, ProDays.left(0, 10))
    }
}
