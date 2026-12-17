package ir.metromax.engine

import ir.metromax.data.reference.CellStationEntity
import ir.metromax.data.reference.LineEntity
import ir.metromax.data.reference.ReferenceBuilder
import ir.metromax.data.reference.ReferenceRows
import ir.metromax.data.reference.RouteEntity
import ir.metromax.data.reference.RouteStopEntity
import ir.metromax.data.reference.StationEntity
import ir.metromax.model.CellObservation
import ir.metromax.model.GpsFix
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.model.Route
import ir.metromax.model.ServingKey
import ir.metromax.model.Station
import ir.metromax.model.TransitMode
import ir.metromax.schedule.BrtRide
import ir.metromax.schedule.DayType
import ir.metromax.schedule.LineTiming
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.schedule.Timetable
import ir.metromax.tracking.ModeArbiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrtTest {
    // Three BRT stations ~500 m apart going north, and one metro station to the side.
    private val brtLine = Line("brt-7", "BRT7", "تندرو ۷", "BRT 7", 0xFFC2185B, Line.BRT_NETWORK)
    private val metroLine = Line("tehran-1", "1", "خط ۱", "Line 1", 0xFFFF0F04, "متروی تهران")
    private val stations = listOf(
        Station(5001, "الف", "A", 35.7000, 51.4000),
        Station(5002, "ب", "B", 35.7045, 51.4000),
        Station(5003, "ج", "C", 35.7090, 51.4000),
        Station(1, "مترو", "M", 35.7000, 51.4200),
        Station(2, "مترو ۲", "M2", 35.7100, 51.4200),
    )
    private val network = MetroNetwork(
        listOf(brtLine, metroLine), stations,
        listOf(
            Route("brt-7:a", "brt-7", "", "", listOf(5001, 5002, 5003)),
            Route("brt-7:b", "brt-7", "", "", listOf(5003, 5002, 5001)),
            Route("tehran-1:a", "tehran-1", "", "", listOf(1, 2)),
        ),
    )
    private val brt = network.subnetwork(TransitMode.BRT)
    private val gps = GpsPositioning(brt.stations.associate { it.id to (it.lat!! to it.lon!!) })

    private fun fix(
        t: Long,
        lat: Double,
        lon: Double = 51.4000,
        acc: Float = 8f,
        speed: Float? = 0f
    ) =
        GpsFix(t, lat, lon, acc, speed)

    private fun snap(t: Long, cid: Long? = null) =
        RadioSnapshot(t, emptyList(), listOfNotNull(cid?.let {
            CellObservation(0, "432", "11", Rat.LTE, true, 1, it, 1, 100, -80, -10)
        }))

    @Test
    fun subnetworksSplitByMode() {
        assertEquals(listOf(5001, 5002, 5003), brt.stations.map { it.id })
        assertEquals(listOf(1, 2), network.subnetwork(TransitMode.METRO).stations.map { it.id })
        assertEquals(TransitMode.BRT, brtLine.mode)
        assertEquals(TransitMode.METRO, metroLine.mode)
    }

    @Test
    fun referenceSplitsCellsByMode() {
        val rows = ReferenceRows(
            lines = listOf(
                LineEntity("tehran-1", "1", "خط ۱", "", "#FF0000", "متروی تهران"),
                LineEntity("brt-7", "BRT7", "تندرو ۷", "", "#C2185B", Line.BRT_NETWORK)
            ),
            stations = stations.map {
                StationEntity(
                    it.id,
                    it.nameFa,
                    it.nameEn,
                    it.lat,
                    it.lon,
                    null,
                    null,
                    null
                )
            },
            routes = listOf(
                RouteEntity("tehran-1:a", "tehran-1", "", ""),
                RouteEntity("brt-7:a", "brt-7", "", "")
            ),
            routeStops = listOf(
                RouteStopEntity("tehran-1:a", 0, 1, 1), RouteStopEntity("tehran-1:a", 1, 2, 1),
                RouteStopEntity("brt-7:a", 0, 5001, 1), RouteStopEntity("brt-7:a", 1, 5002, 1)
            ),
            cellStations = listOf(
                CellStationEntity("432", "11", "LTE", 10, 1, 1.0, 5, null, null),
                CellStationEntity("432", "11", "LTE", 20, 5002, 1.0, 5, null, null)
            ),
            neighborStations = emptyList(), meta = emptyList(), trackBends = emptyList(),
        )
        val ref = ReferenceBuilder.build(rows)
        assertEquals(listOf(1, 2), ref.metro.stations.map { it.id })
        assertEquals(listOf(5001, 5002), ref.brt!!.stations.map { it.id })
        assertEquals(
            listOf(1),
            ref.knowledge.forServing(ServingKey("432", "11", Rat.LTE, 10)).map { it.stationId })
        assertTrue(ref.knowledge.forServing(ServingKey("432", "11", Rat.LTE, 20)).isEmpty())
        assertEquals(
            listOf(5002),
            ref.brtKnowledge.forServing(ServingKey("432", "11", Rat.LTE, 20)).map { it.stationId })
    }

    @Test
    fun gpsPlacesTheBusAtTheNearestStationOnly() {
        val e = gps.evidence(fix(0, 35.70005))
        assertEquals(setOf(5001), e.scores.keys)
        // Half-way between two stations nothing is near: nothing announced while driving.
        assertTrue(gps.evidence(fix(0, 35.70225)).isEmpty)
        // A rough fix is not used at all.
        assertFalse(gps.usable(fix(0, 35.7, acc = 80f), 0))
        assertFalse(gps.usable(fix(0, 35.7), 20_000))
    }

    @Test
    fun gpsSpeedTellsStandingFromDriving() {
        assertEquals(MotionState.STILL, gps.motion(fix(0, 35.7, speed = 0.3f)))
        assertEquals(MotionState.MOVING, gps.motion(fix(0, 35.7, speed = 9f)))
        assertNull(gps.motion(fix(0, 35.7, speed = null)))
    }

    @Test
    fun engineFollowsTheBusByGps() {
        val eng = TrackingEngine(brt, CellKnowledge.Empty, EngineConfig(meanHopSeconds = 90.0), gps)
        var t = 1_000L
        fun scan(lat: Double, speed: Float) =
            eng.onScan(snap(t), fix(t, lat, speed = speed)).also { t += 3_000 }
        repeat(3) { scan(35.70002, 0f) }
        assertEquals(5001, eng.currentEstimate().stationId)
        assertEquals(PositionSource.GPS, eng.currentEstimate().source)
        // Driving north to B: arrival only once there.
        for (lat in listOf(35.7010, 35.7020, 35.7030, 35.7040)) scan(lat, 9f)
        assertEquals(5001, eng.currentEstimate().stationId)
        repeat(3) { scan(35.70452, 0f) }
        assertEquals(5002, eng.currentEstimate().stationId)
        assertEquals(5003, eng.currentEstimate().nextStationId)
    }

    @Test
    fun cellsStandInWhenTheGpsIsLost() {
        // Cell 777 learned at station B (heard there 4 times with a precise fix).
        val knowledge = CellKnowledge.Empty.plusLearned(
            mapOf(ServingKey("432", "11", Rat.LTE, 777) to mapOf(5002 to 4)),
            3
        )
        // One learned cell: the first-station rule is relaxed for this fallback check.
        val eng = TrackingEngine(
            brt,
            knowledge,
            EngineConfig(meanHopSeconds = 90.0, firstMinWitnesses = 1, firstLonelyScore = 0),
            gps
        )
        var t = 1_000L
        repeat(4) { eng.onScan(snap(t, cid = 777), fix = null); t += 3_000 }
        assertEquals(5002, eng.currentEstimate().stationId)
        assertEquals(PositionSource.CELLS, eng.currentEstimate().source)
    }

    @Test
    fun learnedCellsNeedSamplesAndNeverOverrideVerifiedOnes() {
        val key = ServingKey("432", "11", Rat.LTE, 5)
        val verified = CellKnowledge(mapOf(key to listOf(StationLikelihood(5001, 1.0))), emptyMap())
        val merged = verified.plusLearned(
            mapOf(
                key to mapOf(5003 to 10),
                ServingKey("432", "11", Rat.LTE, 6) to mapOf(5002 to 2)
            ), 3
        )
        assertEquals(listOf(5001), merged.forServing(key).map { it.stationId })
        assertTrue(merged.forServing(ServingKey("432", "11", Rat.LTE, 6)).isEmpty())
    }

    @Test
    fun busEtaWaitsHalfAHeadwayThenOneHopPerStation() {
        val timing = LineTiming("brt-7", hopS = 100, headwayDayS = 120, headwayNightS = 1200)
        val advisor =
            ScheduleAdvisor(network, Timetable.Empty, lineTimes = mapOf("brt-7" to timing))
        val plan = network.plan(5001, 5003)!!
        val noon = 12 * 3600
        // Waiting at A by day: 60 s for a bus, then two hops.
        val waiting = advisor.journey(
            plan,
            null,
            noon,
            DayType.WEEKDAY,
            BrtRide(onBoard = false)
        )!!.legs.single()
        assertEquals(noon + 60, waiting.departS)
        assertEquals(noon + 60 + 200, waiting.arriveS)
        // At night a bus comes every 20 min: a 10 min wait.
        assertEquals(
            23 * 3600 + 600 + 200,
            advisor.journey(plan, null, 23 * 3600, DayType.WEEKDAY)!!.arriveS
        )
        // On board, 40 s after leaving A, and this ride's hops took 160 s: (2*100 + 160*2) / 4 = 130 s per hop.
        val riding = advisor.journey(
            plan, null, noon, DayType.WEEKDAY,
            BrtRide(onBoard = true, measuredHopsS = listOf(160, 160), sinceDepartS = 40)
        )!!.legs.single()
        assertNull(riding.departS)
        assertEquals(noon + 2 * 130 - 40, riding.arriveS)
    }

    @Test
    fun legacyDaytimeMetadataDoesNotDisableNightBusAdvice() {
        val timing = LineTiming("brt-7", 100, 360, 360, firstS = 6 * 3600, lastS = 22 * 3600 + 1800)
        assertTrue(timing.runsAt(12 * 3600))
        assertFalse(timing.runsAt(23 * 3600 + 1800))
        val advisor =
            ScheduleAdvisor(network, Timetable.Empty, lineTimes = mapOf("brt-7" to timing))
        assertFalse(
            advisor.journey(
                network.plan(5001, 5003)!!,
                null,
                23 * 3600 + 1800,
                DayType.WEEKDAY
            )!!.missedLastTrain
        )
    }

    @Test
    fun arbiterSwitchesAfterTwoAgreeingScans() {
        val a = ModeArbiter()
        assertEquals(TransitMode.METRO, a.onScan(metroKnownCells = 0, nearBrt = true))
        assertEquals(TransitMode.BRT, a.onScan(metroKnownCells = 0, nearBrt = true))
        // Between stations / GPS lost: stays.
        assertEquals(TransitMode.BRT, a.onScan(metroKnownCells = 0, nearBrt = false))
        // A metro cell heard from the street while by a BRT station does not switch.
        assertEquals(TransitMode.BRT, a.onScan(metroKnownCells = 1, nearBrt = true))
        a.onScan(metroKnownCells = 2, nearBrt = false)
        assertEquals(TransitMode.METRO, a.onScan(metroKnownCells = 2, nearBrt = false))
    }

    @Test
    fun nearBrtNeedsAPreciseFreshFix() {
        assertTrue(ModeArbiter.nearBrt(gps, fix(0, 35.7008), 0))                   // ~90 m from A
        assertFalse(ModeArbiter.nearBrt(gps, fix(0, 35.7008, acc = 30f), 0))
        assertFalse(
            ModeArbiter.nearBrt(
                gps,
                fix(0, 35.7000, lon = 51.4200),
                0
            )
        )   // at the metro, 1.8 km away
        assertFalse(ModeArbiter.nearBrt(null, fix(0, 35.7), 0))
    }
}
