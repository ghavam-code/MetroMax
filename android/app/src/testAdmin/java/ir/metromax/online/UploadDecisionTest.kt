package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Test

class UploadDecisionTest {
    @Test fun requireReceiptAndRetryOnlyTransientFailures() {
        assertEquals(UploadDecision.ACCEPT, UploadDecision.classify(200, "true"))
        assertEquals(UploadDecision.STOP, UploadDecision.classify(204, ""))
        assertEquals(UploadDecision.SKIP, UploadDecision.classify(200, "false"))
        assertEquals(UploadDecision.SKIP, UploadDecision.classify(413, ""))
        assertEquals(UploadDecision.STOP, UploadDecision.classify(403, ""))
        assertEquals(UploadDecision.RETRY, UploadDecision.classify(429, ""))
        assertEquals(UploadDecision.RETRY, UploadDecision.classify(503, ""))
    }
}
