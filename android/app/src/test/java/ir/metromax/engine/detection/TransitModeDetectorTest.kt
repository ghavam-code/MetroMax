package ir.metromax.engine.detection

import ir.metromax.engine.CellKnowledge
import ir.metromax.engine.StationLikelihood
import ir.metromax.model.*
import ir.metromax.tracking.DetectionJournal
import org.junit.Assert.*
import org.junit.Test

/** Synthetic radio fixtures; the original 617-scan survey had no saved cell identities. */
class TransitModeDetectorTest {
    private val cell = CellObservation(0, "432", "11", Rat.LTE, true, 1, 123L, 3, 5, -78, -8)
    private val knowledge = CellKnowledge(mapOf(cell.servingKey!! to listOf(StationLikelihood(132, 1.0))), emptyMap())
    private val metro = MetroNetwork(listOf(Line("m", "", "", "", 0L)),
        listOf(Station(132, "", "", 35.0, 51.0), Station(21, "", "", 35.01, 51.0, surface = true)),
        listOf(Route("r", "m", "", "", listOf(132, 21))))
    private val bus = MetroNetwork(listOf(Line("b", "", "", "", 0L, Line.BRT_NETWORK)),
        listOf(Station(5080, "", "", 35.0, 51.0), Station(5081, "", "", 35.003, 51.0)),
        listOf(Route("b", "b", "", "", listOf(5080, 5081))))
    private val detector = TransitModeDetector(metro, bus, knowledge)
    private fun scan(t: Long, cells: List<CellObservation> = listOf(cell)) = RadioSnapshot(t, emptyList(), cells)

    @Test fun singleSlowFixCannotConfirmIndependentArrival() {
        val fast = GpsFix(0, 35.0093, 51.0, 10f, 6f)
        val slow = GpsFix(7000, 35.0098, 51.0, 10f, 1f)
        detector.observe(scan(0, emptyList()), fast, fast, null)
        assertFalse(detector.observe(scan(7000, emptyList()), slow, slow, null).confirmed)
    }

    @Test fun surfaceTrainSlowsBeforeLosingGpsUnderTheRoof() {
        fun sample(t: Long, metres: Int, speed: Float): DetectionDecision {
            val fix = GpsFix(t, 35.01 - metres / METERS_PER_DEGREE_LAT, 51.0, 15f, speed)
            return detector.observe(scan(t, emptyList()), fix, fix, null)
        }
        assertFalse(sample(0, 55, 5.13f).confirmed)
        assertFalse(sample(7000, 44, 1.53f).confirmed)
        assertFalse(sample(7000, 44, 1.53f).confirmed)
        val arrival = sample(14000, 36, 1.63f)
        assertTrue(arrival.confirmed)
        assertEquals(21, arrival.station)
        assertFalse(sample(21000, 60, 8f).confirmed)
    }

    @Test fun weakStreetFixIsProvisionalUntilBothSimsAgreeOnTheMetro() {
        val fix = GpsFix(1000, 35.0, 51.0, 100f)
        val initial = detector.observe(scan(1000, emptyList()), fix, fix, 5080)
        assertEquals(TransitMode.BRT, initial.mode)
        assertFalse(initial.confirmed)
        val cells = listOf(cell, cell.copy(slot = 1))
        val first = detector.observe(scan(4000, cells), fix, fix, 5080)
        assertFalse(first.confirmed)
        val result = detector.observe(scan(10000, cells), fix, fix, 5080)
        assertEquals(TransitMode.METRO, result.mode)
        assertEquals(132, result.station)
        assertEquals(1, result.specific)
        assertEquals(2, result.slots)
        assertTrue(result.confirmed)
    }

    @Test fun oldTowhidPointCannotDefeatStrongModafeanCells() {
        val old = GpsFix(1_000, 35.0, 51.0, 100f)
        repeat(617) { index ->
            val t = 19_648L + index * 3_000
            val result = detector.observe(scan(t), old, old, null)
            assertEquals(132, result.station)
            assertEquals(index >= 2, result.confirmed)
            if (index > 4) assertEquals(GpsQuality.STALE, result.quality)
        }
    }

    @Test fun freshStreetFixWinsAndOldModemReadingCannotAccumulateVotes() {
        for (t in 1_000L..10_000L step 3_000) {
            val gps = GpsFix(t, 35.0, 51.0, 10f)
            val street = detector.observe(scan(t), gps, gps, 5080)
            assertEquals(TransitMode.BRT, street.mode)
            assertFalse(street.confirmed)
        }
        for (t in 20_000L..32_000L step 3_000) {
            val stale = scan(t, listOf(cell.copy(ageMs = t - 20_000)))
            assertFalse(detector.observe(stale, null, null, null).confirmed)
        }
    }

    @Test fun missingSignalsAndWeakCellsDoNotSwitch() {
        repeat(10) {
            val t = 30_000L + it * 3_000
            assertNull(detector.observe(scan(t, emptyList()), null, null, null).mode)
            assertFalse(detector.observe(scan(t, listOf(cell.copy(rsrp = -115))), null, null, null).confirmed)
        }
    }

    @Test fun onlyMovingBetweenBusStopsConfirmsRoadTravel() {
        repeat(6) {
            val t = 30_000L + it * 3_000
            val fix = GpsFix(t, 35.0 + it * 0.0006, 51.0, 10f)
            val result = detector.observe(scan(t), fix, fix, if (it == 5) 5081 else 5080)
            assertEquals(it == 5, result.confirmed)
        }
    }

    @Test fun surfacePlatformOutranksPassingBus() {
        var result: DetectionDecision? = null
        repeat(6) {
            val t = 20_000L + it * 3_000
            val fix = GpsFix(t, 35.01, 51.0, 10f)
            result = detector.observe(scan(t, emptyList()), fix, fix, null)
        }
        assertEquals(21, result?.station)
        assertTrue(result!!.confirmed)
    }

    @Test fun pressureAloneNeverPlacesTheRider() {
        val trend = PressureTrend()
        assertFalse(trend.observe(0, 900f))
        assertFalse(trend.observe(3_000, 900.3f))
        assertFalse(trend.observe(6_000, 900.6f))
        assertTrue(trend.observe(9_000, 901f))
        assertFalse(trend.observe(80_000, 902f))
        repeat(8) {
            assertNull(detector.observe(scan(it * 3_000L, emptyList()), null, null, null, 900f + it).mode)
        }
    }

    @Test fun preciseMovingFixDoesNotConfirmPassingSurfaceStation() {
        repeat(8) {
            val t = 10_000L + it * 3_000
            val fix = GpsFix(t, 35.01, 51.0, 12f, speedMps = 10f)
            assertFalse(detector.observe(scan(t, emptyList()), fix, fix, null).confirmed)
        }
    }

    @Test fun rawSurveyDetailsRetainQualityAndFlagStreetCells() {
        val raw = GpsFix(10, 35.0, 51.0, 12f, bearing = 90f)
        val snapshot = scan(12)
        val result = detector.observe(snapshot, raw, null, null)
        val text = DetectionJournal.detail(result, snapshot, raw, false, true, null)
        assertTrue(text.startsWith("raw_only=true "))
        assertTrue(text.contains("REJECTED"))
        assertTrue(text.contains("bearing=90"))
    }
}
