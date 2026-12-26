package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.model.GpsFix
import ir.metromax.model.TransitMode
import ir.metromax.planner.Leg
import ir.metromax.planner.Place
import ir.metromax.planner.PlannedWay
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A way of bus and metro followed leg by leg (owner, Dec 2026). */
class MixedWayTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    private val bus = TripLeg(TransitMode.BRT, listOf(105417, 105429))
    private val metro = TripLeg(TransitMode.METRO, listOf(142, 141, 140))

    @Test
    fun each_leg_is_a_trip_of_its_own_and_only_the_last_warns() {
        val way =
            WayLegs(Trip(140, alarmStopsBefore = 2, originId = 105417, legs = listOf(bus, metro)))
        assertEquals(Trip(105429, 0, 105417), way.legTrip())
        assertFalse(way.isLast)
        // Not the leg's end: nothing changes.
        assertFalse(way.ended(105417))
        assertTrue(way.ended(105429))
        assertEquals(Trip(140, 2, 142), way.legTrip())
        assertTrue(way.isLast)
        // The real destination is not a change.
        assertFalse(way.ended(140))
    }

    @Test
    fun the_metro_takes_over_a_bus_leg_at_a_station_of_the_next_metro_leg() {
        val way = WayLegs(Trip(140, legs = listOf(bus, metro)))
        assertFalse(way.metroReached(35))
        assertTrue(way.metroReached(141))
        assertEquals(Trip(140, 1, 141), way.legTrip(from = 141))
        // A metro leg is never taken over again.
        assertFalse(way.metroReached(140))
    }

    @Test
    fun rides_of_one_mode_make_one_leg_and_a_walk_starts_the_next() {
        val modes = mapOf(
            "brt-7" to TransitMode.BRT,
            "tehran-7" to TransitMode.METRO,
            "tehran-2" to TransitMode.METRO
        )
        val way = PlannedWay(
            listOf(
                Leg.Walk("a", "b", 100, 80),
                Leg.Ride("brt-7", listOf(105417, 105429), 60, 120),
                Leg.Walk("b", "c", 300, 240),
                Leg.Ride("tehran-7", listOf(142, 141, 35), 120, 400),
                Leg.Ride("tehran-2", listOf(35, 36), 120, 100),
            )
        )
        assertEquals(
            listOf(bus, TripLeg(TransitMode.METRO, listOf(142, 141, 35, 36))),
            way.tripLegs { modes[it] })
        // The metro alone is no mixed way.
        assertTrue(PlannedWay(way.legs.drop(3)).tripLegs { modes[it] }.isEmpty())
    }

    @Test
    fun a_mark_on_the_bus_places_the_trip_at_once() {
        val ref = reference()
        val brt = ref.brt!!
        val tracker = BrtTracker(brt, positions(ref))
        tracker.startTrip(Trip(105429, 0, 105417))
        val events = tracker.confirmStation(105429, 1_000L).events
        assertTrue(events.any { it is EngineEvent.Arrived && it.stationId == 105429 && it.byUser })
        assertTrue(events.any { it is EngineEvent.DestinationReached && it.destinationId == 105429 })
    }

    /** The owner's way of 5 Dec 2026: from the Aemeh Athar BRT stop to Navvab, by bus then line 7. */
    @Test
    fun the_planner_takes_the_bus_from_a_brt_stop_to_the_metro() {
        val ref = reference()
        val net = ref.network
        val from = net.stationById.getValue(105417)
        val to = net.stationById.getValue(35)
        val way = TripPlanner(net, ref.lineTimes).plan(
            Place(from.nameFa, from.lat!!, from.lon!!, 105417),
            Place(to.nameFa, to.lat!!, to.lon!!, 35),
            9 * 3600
        )!!
        val legs = way.tripLegs { net.lineById[it]?.mode }
        println("planned legs: $legs")
        assertEquals(TransitMode.BRT, legs.first().mode)
        assertEquals(105417, legs.first().fromId)
        // As the owner rode it: off the bus at 105429, on line 7 at Basij.
        assertEquals(105429, legs.first().toId)
        assertEquals(TransitMode.METRO, legs.last().mode)
        assertEquals(142, legs.last().fromId)
        assertEquals(35, legs.last().toId)
    }

    /**
     * The same ride replayed (its own GPS fixes, without the hand marks): the bus leg's end is announced by the GPS
     * before the metro found Basij.
     */
    @Test
    fun the_recorded_bus_leg_is_announced_by_gps() {
        val file = File(repo, "data/incoming/metromax-417102ab-20261205-092509.json")
        assumeTrue(file.exists())
        val ref = reference()
        val tracker = BrtTracker(ref.brt!!, positions(ref))
        tracker.startTrip(Trip(105429, 0, 105417))
        val session = Json { ignoreUnknownKeys = true }.decodeFromString(
            ExportDoc.serializer(),
            file.readText()
        ).sessions.first()
        val basijAt = 1_796_448_589_854L
        val announced =
            session.scans.sortedBy { it.t }.filter { it.t < basijAt }.firstNotNullOfOrNull { scan ->
                val g = scan.gps ?: return@firstNotNullOfOrNull null
                tracker.onFix(GpsFix(scan.t, g.lat, g.lon, g.acc, g.speed), scan.t).events
                    .filterIsInstance<EngineEvent.Arrived>().firstOrNull { it.stationId == 105429 }
                    ?.let { scan.t }
            }
        assertTrue("105429 was not announced by GPS before Basij", announced != null)
    }

    private fun reference() = run {
        assumeTrue(File(repo, "android/app/src/main/assets/database/metro.db").exists())
        ReplayTest().loadReferenceForTmp()
    }

    private fun positions(ref: ir.metromax.data.reference.ReferenceData) =
        ref.brt!!.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
}
