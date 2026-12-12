package ir.metromax.tracking

import ir.metromax.data.history.RideEntity
import ir.metromax.data.history.RideSink
import ir.metromax.data.history.VisitEntity
import ir.metromax.engine.EngineEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class RideRecorderTest {
    private val log = mutableListOf<String>()
    private var ids = 0
    private val sink = object : RideSink {
        override suspend fun ride(ride: RideEntity) {
            log += "ride ${ride.id} ${ride.originId}->${ride.destinationId}"
        }

        override suspend fun visit(visit: VisitEntity) {
            log += "visit ${visit.rideId} ${visit.stationId}"
        }

        override suspend fun plan(rideId: String, originId: Int?, destinationId: Int) {
            log += "plan $rideId $destinationId"
        }

        override suspend fun reached(rideId: String) {
            log += "reached $rideId"
        }
    }
    private val closed = mutableListOf<String>()
    private val recorder =
        RideRecorder(sink, CoroutineScope(Dispatchers.Unconfined), { "r${++ids}" }) { closed += it }

    private fun arrive(
        station: Int,
        minute: Int,
        planned: PlannedWay? = null,
        stops: Boolean = true,
        byUser: Boolean = false
    ) =
        recorder.onArrived(
            EngineEvent.Arrived(station, null, null, stops = stops, byUser = byUser),
            "l1",
            planned,
            false,
            minute * 60_000L
        )

    @Test
    fun stations_gather_into_one_ride_and_repeats_are_not_counted() {
        val way = PlannedWay(1, 3)
        arrive(1, 0, way)
        arrive(2, 2, way)
        arrive(2, 3, way)
        arrive(3, 4, way)
        recorder.onDestination()
        assertEquals(
            listOf("ride r1 1->3", "visit r1 1", "visit r1 2", "visit r1 3", "reached r1"),
            log
        )
    }

    @Test
    fun marks_and_pass_throughs_are_no_visit() {
        arrive(1, 0, byUser = true)
        arrive(2, 1, stops = false)
        recorder.onDestination()
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun a_long_silence_switching_off_or_a_trip_after_arriving_starts_another_ride() {
        arrive(1, 0)
        arrive(2, 31)
        recorder.end()
        arrive(2, 32, PlannedWay(2, 3))
        arrive(3, 34, PlannedWay(2, 3))
        recorder.onDestination()
        arrive(2, 36, PlannedWay(3, 1))
        assertEquals(
            listOf("r1", "r2", "r3", "r4"),
            log.filter { it.startsWith("ride") }.map { it.split(' ')[1] })
        // Each finished ride goes to the outbox, once; the one still under way does not.
        assertEquals(listOf("r1", "r2", "r3"), closed)
    }

    @Test
    fun a_destination_set_on_the_way_is_noted_on_the_same_ride() {
        arrive(1, 0)
        arrive(2, 2, PlannedWay(2, 5))
        assertEquals(listOf("ride r1 null->null", "visit r1 1", "plan r1 5", "visit r1 2"), log)
    }
}
