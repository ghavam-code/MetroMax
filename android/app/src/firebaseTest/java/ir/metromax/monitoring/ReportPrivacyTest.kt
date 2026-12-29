package ir.metromax.monitoring

import org.junit.Assert.*
import org.junit.Test

class ReportPrivacyTest {
    @Test fun managedErrorsAreBoundedAndRedacted() {
        val limit = ReportLimit()
        val category = ErrorCategory.REFERENCE_OPEN
        for (error in listOf(SecurityException(), java.io.IOException(), java.util.concurrent.CancellationException())) {
            assertFalse(limit.claim(category, error, 0))
        }
        val error = IllegalStateException("TOKEN_MARKER")
        assertTrue(limit.claim(category, error, 0))
        assertFalse(limit.claim(category, error, 1))
        assertTrue(limit.claim(category, error, 900000))
        val safe = ReportPrivacy.redact(error, category)
        assertTrue(safe is IllegalStateException)
        assertFalse(safe.stackTraceToString().contains("TOKEN_MARKER"))
    }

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

    @Test fun relayPreservesOriginalOnceEvenWhenSdkReturnsWithoutDelegating() {
        val source = IllegalStateException("TOKEN_MARKER")
        val seen = mutableListOf<Throwable>()
        val relay = CrashRelay { _, error -> seen.add(error) }
        val thread = Thread.currentThread()
        relay.report(thread, source) { t, safe ->
            assertFalse(safe.stackTraceToString().contains("TOKEN_MARKER"))
            relay.uncaughtException(t, safe)
        }
        relay.report(thread, source) { _, _ -> }
        assertEquals(listOf(source, source), seen)
    }

    @Test fun allowlistedPagesOnly() {
        assertEquals("metro_live", ReportPrivacy.section("live"))
        assertEquals("metro_other", ReportPrivacy.section("trip/private"))
    }
}
