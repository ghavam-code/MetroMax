package ir.metromax.tracking

import ir.metromax.engine.detection.GpsQuality
import ir.metromax.model.GpsFix
import ir.metromax.tracking.contract.TrackingProblem
import org.junit.Assert.*
import org.junit.Test

class PositionWarningTest {
    private val sample = GpsFix(0, 0.0, 0.0, 10f)

    @Test fun precisionAgeAndInvalidSamples() {
        for (m in listOf(0,1,15,16,30,31,50,51,99,100,101,150,200,201,250,399,400,401,500)) {
            val quality = GpsQuality.of(sample.copy(accuracyM=m.toFloat()), 0)
            assertEquals(m in 1..50, quality.arrival)
            assertEquals(m in 1..100, quality.approach)
            assertEquals(m in 1..30, quality.recovery)
            assertEquals(m !in 1..100, quality.warning)
        }
        for (age in listOf(-1L,0,5000,5001,10000,10001,20000,20001,30000,30001)) {
            assertEquals(age in 0..10000, GpsQuality.of(sample, age).approach)
        }
        for (invalid in listOf(sample.copy(lat=Double.NaN),sample.copy(lon=181.0),
            sample.copy(speedMps=Float.POSITIVE_INFINITY),sample.copy(accuracyM=Float.NaN))) {
            assertEquals(GpsQuality.REJECTED, GpsQuality.of(invalid,0))
        }
        assertEquals(GpsQuality.REJECTED, GpsQuality.of(sample,0,true))
    }

    @Test fun silentTunnelAndDebouncedBusWarning() {
        val w = PositionWarning()
        val radio = TrackingProblem.NO_CELLS
        assertEquals(radio,w.resolve(radio,false,GpsQuality.MISSING,0))
        assertNull(w.resolve(radio,true,GpsQuality.GOOD,0))
        assertNull(w.resolve(radio,true,GpsQuality.MISSING,1))
        assertEquals(TrackingProblem.GPS_POOR,w.resolve(radio,true,GpsQuality.STALE,12001))
        assertEquals(TrackingProblem.GPS_POOR,w.resolve(radio,true,GpsQuality.GOOD,15001))
        assertEquals(TrackingProblem.GPS_POOR,w.resolve(null,true,GpsQuality.REJECTED,16000))
        assertEquals(TrackingProblem.GPS_POOR,w.resolve(null,true,GpsQuality.EXCELLENT,17000))
        assertNull(w.resolve(null,true,GpsQuality.EXCELLENT,20000))
        for (p in listOf(TrackingProblem.AIRPLANE,TrackingProblem.LOCATION_OFF,TrackingProblem.NO_LOCATION_PERMISSION)) {
            assertEquals(p,w.resolve(p,true,GpsQuality.MISSING,30000))
        }
    }
}
