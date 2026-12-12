package ir.metromax.planner

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentOriginsTest {
    @Test
    fun recentStationsStayDistinctAndSeparateForEachCity() {
        var history = RecentOrigins.record(emptyMap(), "tehran", 1)
        history = RecentOrigins.record(history, "mashhad", 1001)
        history = RecentOrigins.record(history, "tehran", 2)
        history = RecentOrigins.record(history, "tehran", 3)
        history = RecentOrigins.record(history, "tehran", 2)
        assertEquals(mapOf("tehran" to listOf(2, 3), "mashhad" to listOf(1001)), history)
        assertEquals(history, RecentOrigins.decode(RecentOrigins.encode(history)))
    }
}
