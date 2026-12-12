package ir.metromax.ui.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveLayersTest {
    private val walking = LiveLayers().walking(7).tracking(true)

    @Test
    fun initial_trains_require_access_and_timetable() {
        val initial = LiveLayers()
        assertTrue(initial.showsTrains(true, true))
        assertFalse(initial.showsTrains(false, true))
        assertFalse(initial.showsTrains(true, false))
        assertFalse(initial.toggleTrains().showsTrains(true, true))
        assertFalse(initial.toggleCity().toggleMetro().showsTrains(true, true))
    }

    @Test
    fun a_walk_opens_the_city_map_and_the_first_station_closes_it_and_starts_the_trains() {
        assertTrue(walking.city)
        val found = walking.stationFound(trainsAllowed = true)
        assertFalse(found.city)
        assertTrue(found.trains)
        assertTrue(found.metro)
    }

    @Test
    fun what_the_person_switches_afterwards_stays() {
        var layers = walking.stationFound(true).toggleCity().toggleTrains()
        layers = layers.stationFound(true)
        assertTrue(layers.city)
        assertFalse(layers.trains)
        // The same way again is not a new walk.
        assertEquals(layers, layers.walking(7))
    }

    @Test
    fun trains_switched_off_before_the_station_stay_off_and_without_pro_none_start() {
        assertFalse(walking.toggleTrains().stationFound(true).trains)
        assertFalse(walking.stationFound(trainsAllowed = false).trains)
    }

    @Test
    fun the_next_ride_starts_afresh_and_one_layer_always_shows() {
        val next = walking.toggleTrains().stationFound(true).tracking(false).tracking(true)
            .stationFound(true)
        assertTrue(next.trains)
        assertTrue(LiveLayers().toggleMetro().metro)
        val onlyCity = LiveLayers().toggleCity().toggleMetro()
        assertTrue(onlyCity.stationFound(false).metro)
    }
}
