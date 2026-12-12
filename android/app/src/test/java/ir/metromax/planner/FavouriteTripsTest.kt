package ir.metromax.planner

import ir.metromax.model.City
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavouriteTripsTest {
    private val place = SavedPlace("a", 35.7, 51.4, 1)
    private fun trip(id: Long, name: String = "کار", city: String = "tehran") =
        FavouriteTrip(id, city, name, place, place)

    @Test
    fun at_most_ten_a_city_each_with_a_name_of_ten_letters() {
        var all = emptyList<FavouriteTrip>()
        repeat(12) { all = FavouriteTrips.add(all, trip(it.toLong())) }
        assertEquals(10, all.size)
        assertTrue(FavouriteTrips.isFull(all, "tehran"))
        all = FavouriteTrips.add(all, trip(20, city = "mashhad"))
        assertEquals(11, all.size)
        assertEquals(
            "abcdefghij",
            FavouriteTrips.add(emptyList(), trip(1, "abcdefghijKLM")).single().name
        )
        assertEquals(emptyList<FavouriteTrip>(), FavouriteTrips.add(emptyList(), trip(1, "   ")))
        assertEquals(10, FavouriteTrips.remove(all, 20).size)
    }

    @Test
    fun a_position_starts_a_trip_only_when_fresh_close_and_in_the_city() {
        val now = 1_000_000L
        val fix = GpsFix(now - 1_000, 35.7, 51.4, 20f)
        assertTrue(RecentFix.isUsableIn(fix, City.TEHRAN.map, now))
        assertFalse(RecentFix.isUsableIn(fix, City.MASHHAD.map, now))
        assertFalse(RecentFix.isUsableIn(fix, City.ISFAHAN.map, now))
        assertFalse(RecentFix.isUsableIn(fix.copy(timeMillis = now + 1), City.TEHRAN.map, now))
        assertFalse(RecentFix.isUsableIn(fix.copy(accuracyM = -1f), City.TEHRAN.map, now))
        assertFalse(RecentFix.isUsable(fix, now + RecentFix.MAX_AGE_MS))
        assertFalse(RecentFix.isUsable(GpsFix(now, 35.7, 51.4, 400f), now))
        assertFalse(RecentFix.isUsable(null, now))
    }
}
