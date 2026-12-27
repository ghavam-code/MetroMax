package ir.metromax.data

import ir.metromax.data.journal.OutingExport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutingExportTest {
    @Test
    fun writesOnlyAfterTheOutingHasEnded() {
        assertTrue(OutingExport.mayWrite(serviceRunning = false, openSessions = 0))
        assertFalse(OutingExport.mayWrite(serviceRunning = true, openSessions = 0))
        assertFalse(OutingExport.mayWrite(serviceRunning = false, openSessions = 1))
        assertFalse(OutingExport.mayWrite(serviceRunning = true, openSessions = 1))
        assertFalse(OutingExport.mayWrite(serviceRunning = false, openSessions = 0, outingClosing = true))
    }
}

