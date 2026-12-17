package ir.metromax.engine

import ir.metromax.model.*
import org.junit.Assert.*
import org.junit.Test

/** Relative distances on the existing synthetic northbound test line. */
class BusProgressTest {
    private val stops = listOf(1,2,3,4)
    private fun tracker(spacing: Int = 1000, route: List<Int> = stops): BrtTracker {
        val network = MetroNetwork(
            listOf(Line("B","B","","",0,Line.BRT_NETWORK)),
            stops.map { Station(it,"$it","",(it-1)*spacing/METERS_PER_DEGREE_LAT,0.0) },
            listOf(Route("r","B","","",route))
        )
        return BrtTracker(network,network.stations.associate { it.id to (it.lat!! to it.lon!!) },
            plannedStops=route).also { it.startTrip(Trip(4,originId=1)) }
    }

    private fun BrtTracker.sample(at: Long, metres: Int, acc: Float = 8f) =
        onFix(GpsFix(at,metres/METERS_PER_DEGREE_LAT,0.0,acc),at)

    @Test fun offCourseSamplesAreNotAnOutageAndRecoveryExpires() {
        val progress = BusProgress()
        fun observe(t: Long, onHop: Boolean) = progress.observe(GpsFix(t, 0.0, 0.0, 8f), onHop)
        assertTrue(observe(0, true))
        for (i in 1..4) assertFalse(observe(i * 10_000L, false))
        assertFalse(progress.recovering())
        assertTrue(observe(65_000, false))
        assertTrue(progress.recovering())
        for (i in 1..4) observe(65_000L + i * 10_000L, true)
        assertFalse(progress.recovering())
    }

    @Test fun plannedStopWithWeakFixOnlyWarnsUntilAccurateFix() {
        val bus = tracker()
        val weak = bus.sample(0, 980, 80f)
        assertEquals(2, weak.nearStop)
        assertEquals(1, weak.estimate.stationId)
        assertTrue(weak.events.isEmpty())
        val precise = bus.sample(3_000, 990)
        assertNull(precise.nearStop)
        assertEquals(2, precise.events.filterIsInstance<EngineEvent.Arrived>().single().stationId)
        assertEquals(3, precise.estimate.nextStationId)
    }

    @Test fun crossingsAlwaysWarnBeforeArrival() {
        for (distances in listOf(listOf(600,450,399,320,150,50),listOf(430,290),listOf(500,150),
            listOf(410,390,420,385),listOf(350),listOf(80))) {
            val bus = tracker()
            val updates = (distances + listOf(20,0)).mapIndexed { i,m -> bus.sample(i*12_000L,1000-m) }
            assertEquals(distances.toString(),listOf(2),updates.mapNotNull { it.nearStop })
            assertEquals(listOf(2),updates.flatMap { it.events }.filterIsInstance<EngineEvent.Arrived>().map { it.stationId })
            assertTrue(updates.indexOfFirst { it.nearStop != null } < updates.indexOfFirst { it.events.isNotEmpty() })
            assertEquals(3,updates.last().estimate.nextStationId)
            assertEquals(2,updates.last().estimate.trip?.stopsLeft)
        }
    }

    @Test fun twoAccurateFixesCanStraddleThePlatform() {
        val bus = tracker()
        assertEquals(2, bus.sample(0, 920).nearStop)
        val reverse = tracker()
        reverse.sample(0, 1090)
        assertTrue(reverse.sample(10_000, 920).events.isEmpty())
        val crossed = bus.sample(10_000, 1090)
        assertNull(crossed.nearStop)
        assertEquals(2, crossed.events.filterIsInstance<EngineEvent.Arrived>().single().stationId)
        assertEquals(3, crossed.estimate.nextStationId)
        assertEquals(2, crossed.estimate.trip?.stopsLeft)
        assertTrue(bus.sample(10_000, 1090).events.isEmpty())
    }

    @Test fun repeatedStationRearmsOnlyAfterTheInterveningStop() {
        val bus = tracker(300, listOf(1, 2, 3, 2, 4))
        val updates = listOf(100, 290, 420, 590, 490, 310).mapIndexed { i, m -> bus.sample(i * 10_000L, m) }
        assertEquals(listOf(2, 3, 2), updates.mapNotNull { it.nearStop })
        assertEquals(listOf(2, 3, 2), updates.flatMap { it.events }
            .filterIsInstance<EngineEvent.Arrived>().map { it.stationId })
        assertEquals(4, updates.last().estimate.nextStationId)
    }

    @Test fun aGapNeedsTwoAdvancingFreshFixes() {
        val bus = tracker(300)
        bus.sample(0,0)
        assertTrue(bus.sample(1000,600).events.isEmpty())
        assertTrue(bus.sample(60000,510).events.isEmpty())
        assertTrue(bus.sample(60000,510).events.isEmpty())
        val update = bus.sample(65000,580)
        assertEquals(listOf(3),update.events.filterIsInstance<EngineEvent.Arrived>().map { it.stationId })
        assertEquals(4,update.estimate.nextStationId)
        assertEquals(1,update.events.filterIsInstance<EngineEvent.PreAlarm>().size)
        assertTrue(bus.sample(65000,580).events.isEmpty())
        assertEquals(1,bus.sample(80000,900).events.filterIsInstance<EngineEvent.DestinationReached>().size)
    }

    @Test fun noSkippingWithoutGapOrFromStationaryAndReverseFixes() {
        val bus = tracker(200)
        bus.sample(0,0)
        assertNull(bus.sample(1000,5).nearStop)
        assertEquals(2,bus.sample(5000,100).nearStop)
        assertTrue(bus.sample(14000,400).events.isEmpty())
        assertTrue(bus.sample(50000,390).events.isEmpty())
        assertTrue(bus.sample(55000,360).events.isEmpty())
        assertTrue(bus.sample(57000,360).events.isEmpty())
        assertEquals(1,bus.currentEstimate().stationId)
        bus.startTrip(Trip(4,originId=1))
        assertNull(bus.sample(60000,90,150f).nearStop)
        assertEquals(2,bus.sample(63000,100).nearStop)
    }
}
