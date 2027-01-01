package ir.metromax.online

import org.junit.Assert.*
import org.junit.Test

class RetryAfterTest {
    @Test fun deltaAndHttpDateUseTheSameDeadline() {
        assertEquals(61_000L, RetryAfter.until(" 60 ", 1000))
        assertEquals(61_000L, RetryAfter.until("Thu, 01 Jan 1970 00:01:01 GMT", 1000))
        for (invalid in listOf(null, "0", "-1", "later", Long.MAX_VALUE.toString(),
            "Thu, 01 Jan 1970 00:00:01 GMT")) assertNull(RetryAfter.until(invalid, 1000))
    }
}
