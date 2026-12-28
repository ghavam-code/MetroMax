package ir.metromax.monitoring

import org.junit.Assert.*
import org.junit.Test

class ReportPrivacyTest {
    @Test fun excludesPayloadAndCause() {
        val source = IllegalArgumentException("private", Exception("private"))
        source.addSuppressed(Exception("private"))
        source.stackTrace = Array(80) { StackTraceElement("Example", "call", "private", 23) }
        val safe = ReportPrivacy.redact(source)
        assertFalse(safe.stackTraceToString().contains("private"))
        assertEquals(64, safe.stackTrace.size)
        assertEquals(23, safe.stackTrace.first().lineNumber)
        assertEquals("private", source.message)
    }

    @Test fun allowlistedPagesOnly() {
        assertEquals("metro_live", ReportPrivacy.section("live"))
        assertEquals("metro_other", ReportPrivacy.section("trip/private"))
    }
}
