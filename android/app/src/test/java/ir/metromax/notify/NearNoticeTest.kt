package ir.metromax.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Intermediate stops keep detection only; get-off stops use a dedicated title. */
class NearNoticeTest {
    @Test fun intermediateStopsStaySilent() {
        assertNull(NearNotice.kind(getOff = false, destination = false))
        assertNull(NearNotice.kind(getOff = false, destination = true))
    }

    @Test fun destinationAndTransferKeepTheirOwnNotice() {
        assertEquals(NearNotice.Kind.DESTINATION, NearNotice.kind(getOff = true, destination = true))
        assertEquals(NearNotice.Kind.TRANSFER, NearNotice.kind(getOff = true, destination = false))
    }

    @Test fun aRideKeepsArrivalOrderAndOnlyGetOffNearNotices() {
        data class Step(val station: Int, val near: Boolean, val getOff: Boolean, val destination: Boolean)
        val ride = listOf(
            Step(5064, near = false, getOff = false, destination = false),
            Step(5063, near = true, getOff = false, destination = false),
            Step(5063, near = false, getOff = false, destination = false),
            Step(5062, near = true, getOff = true, destination = false),
            Step(5062, near = false, getOff = true, destination = false),
            Step(101, near = true, getOff = true, destination = true),
            Step(101, near = false, getOff = true, destination = true),
        )
        val shown = ride.mapNotNull { step ->
            when {
                step.near -> NearNotice.kind(step.getOff, step.destination)?.let { it to step.station }
                else -> "ARRIVAL" to step.station
            }
        }
        assertEquals(
            listOf(
                "ARRIVAL" to 5064,
                "ARRIVAL" to 5063,
                NearNotice.Kind.TRANSFER to 5062,
                "ARRIVAL" to 5062,
                NearNotice.Kind.DESTINATION to 101,
                "ARRIVAL" to 101,
            ),
            shown,
        )
        assertEquals(2, shown.count { it.first is NearNotice.Kind })
    }
}
