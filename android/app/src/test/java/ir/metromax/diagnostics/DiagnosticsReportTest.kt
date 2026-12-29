package ir.metromax.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {
    @Test fun irregularScanIntervals() {
        org.junit.Assert.assertNull(meanScanGap(100, 100, 1))
        org.junit.Assert.assertEquals(4000L, meanScanGap(100, 12100, 4))
    }

    @Test
    fun markdownKeepsCountersAndDropsPrivateFields() {
        val snap = DiagnosticsSnapshot(
            versionName = "1.1.161", versionCode = 165, reportMs = 10,
            gpsRequested = true, gpsRegistered = true, gpsReasons = listOf("survey"),
            gpsClients = listOf("survey"), gpsOnMs = 1000, gpsStarts = 1, gpsStops = 0,
            gpsFixes = 3, gpsFixGapMs = 2000, lastFixAgeMs = 400, lastFixAccuracyM = 12f,
            modem = mapOf(0 to ModemCounts(4, 2, 1, 1), 1 to ModemCounts(3, 3, 0, 0)),
            cellScans = 4, meanCellGapMs = 4000, cellScanGapMs = 3000, cellBySlot = mapOf(0 to 4, 1 to 4),
            tripOn = true, surveyOn = true, autoLog = false, vehicle = "metro",
            undergroundHold = false, serviceMs = 5000, wakeHeld = true, wakeMs = 5000,
        )
        val text = DiagnosticsReport.markdown(snap, snap)
        assertTrue(text.contains("gps_registered: true"))
        assertFalse(text.contains("gps_hardware_on:"))
        org.junit.Assert.assertEquals(snap, DiagnosticsReport.read(DiagnosticsReport.markdown(snap, null)))
        assertTrue(text.contains("survey_on: true"))
        assertTrue(text.contains("## last"))
        assertFalse(text.contains("lat"))
        assertFalse(text.contains("token"))
        assertTrue(text.length <= DiagnosticsReport.MAX_CHARS)
    }
}
