package ir.metromax.profile

import ir.metromax.history.RideRecord
import ir.metromax.history.Visit
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RidePointsTest {
    private fun at(day: Int, hour: Int) =
        LocalDateTime.of(2026, 12, day, hour, 0).atZone(ZoneId.of("Asia/Tehran")).toInstant()
            .toEpochMilli()

    private fun ride(id: String, start: Long, vararg stations: Int) =
        RideRecord(
            id,
            start,
            stations.first(),
            stations.last(),
            true,
            false,
            stations.mapIndexed { i, s -> Visit(s, start + i * 120_000L) })

    @Test
    fun a_ride_earns_stations_new_stations_and_the_trip_as_the_server_counts() {
        // 3 stations x 10, all new x 30, one trip 20.
        assertEquals(140, RidePoints.of(listOf(ride("a", at(1, 8), 1, 2, 3))))
        // The same stations again the next day: no longer new.
        assertEquals(
            140 + 50,
            RidePoints.of(listOf(ride("a", at(1, 8), 1, 2, 3), ride("b", at(2, 8), 3, 2, 1)))
        )
        // One station only: no trip.
        assertEquals(40, RidePoints.of(listOf(ride("a", at(1, 8), 7))))
    }

    @Test
    fun a_day_never_gives_more_than_the_cap_and_a_new_day_starts_again() {
        val many = (1..60).toList().toIntArray()
        assertEquals(1500, RidePoints.of(listOf(ride("a", at(1, 8), *many))))
        assertEquals(
            1500,
            RidePoints.of(listOf(ride("a", at(1, 8), *many), ride("b", at(1, 18), 1, 2)))
        )
        // Next day: stations 1 and 2 were reached yesterday (even past the cap), so only 10 + 10 + 20.
        assertEquals(
            1540,
            RidePoints.of(listOf(ride("a", at(1, 8), *many), ride("b", at(2, 8), 1, 2)))
        )
        // A smaller cap from the server's settings.
        assertEquals(100, RidePoints.of(listOf(ride("a", at(1, 8), 1, 2, 3)), cap = 100))
    }

    @Test
    fun rides_are_counted_oldest_first_whatever_order_they_come_in() {
        val early = ride("a", at(1, 8), 1, 2)
        val late = ride("b", at(3, 8), 2, 3)
        assertEquals(RidePoints.of(listOf(early, late)), RidePoints.of(listOf(late, early)))
    }

    @Test
    fun the_server_decides_step_one_and_only_raises_the_documents() {
        val p = Profile().withServerKyc(1)
        assertEquals(true, p.verified)
        assertEquals(false, p.idCardSubmitted)
        assertEquals(true, Profile().withServerKyc(3).licenseSubmitted)
        // An administrator may undo step 1 on the server (owner, Dec 2026); the phone follows.
        assertEquals(false, p.withServerKyc(0).verified)
    }
}
