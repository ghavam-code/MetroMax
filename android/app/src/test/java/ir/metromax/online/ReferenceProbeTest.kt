package ir.metromax.online

import org.junit.Assert.*
import org.junit.Test

class ReferenceProbeTest {
    @Test fun onlyRestrictedInternetAndBoundedFrequency() {
        assertFalse(ReferenceUpdates.shouldProbe(false, false, 0, null))
        assertFalse(ReferenceUpdates.shouldProbe(true, true, 0, null))
        assertTrue(ReferenceUpdates.shouldProbe(true, false, 0, null))
        assertFalse(ReferenceUpdates.shouldProbe(true, false, 60_009, 10))
        assertTrue(ReferenceUpdates.shouldProbe(true, false, 60_010, 10))
    }
}
