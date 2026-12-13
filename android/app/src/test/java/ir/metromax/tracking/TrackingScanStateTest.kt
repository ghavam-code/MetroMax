package ir.metromax.tracking

import ir.metromax.engine.Estimate
import ir.metromax.model.MotionReading
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.TransitMode
import ir.metromax.schedule.DayType
import ir.metromax.schedule.ScheduleInfo
import ir.metromax.sensors.WalkReading
import ir.metromax.tracking.contract.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingScanStateTest {
    @Test
    fun scanPublicationPreservesAlarmAndKeepsCachedScheduleOnlyOnMetro() {
        val schedule =
            ScheduleInfo(DayType.entries.first(), 0, null, emptyList(), null, emptyList())
        val previous = TrackingState(schedule = schedule, recordedScans = 2, alarmRinging = true)
        val snapshot = RadioSnapshot(0, emptyList(), emptyList())

        val metro = previous.withScan(
            Estimate.Empty, snapshot, MotionReading.Unknown, WalkReading.None, null, null,
            null, true, TransitMode.METRO, true, null, 2 to 30,
        )
        val brt = metro.withScan(
            Estimate.Empty, snapshot, MotionReading.Unknown, WalkReading.None, null, null,
            null, false, TransitMode.BRT, true, null, 2 to 30,
        )
        assertNull(metro.brtStopId)
        assertNull(metro.brtStopDistanceM)
        assertSame(schedule, metro.schedule)
        assertSame(snapshot, brt.snapshot)
        assertNull(brt.schedule)
        assertEquals(3, metro.recordedScans)
        assertEquals(3, brt.recordedScans)
        assertEquals(2, brt.brtStopId)
        assertEquals(30, brt.brtStopDistanceM)
        assertTrue(brt.alarmRinging)
    }
}
