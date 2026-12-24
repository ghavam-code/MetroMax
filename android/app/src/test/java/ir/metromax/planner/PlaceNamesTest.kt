package ir.metromax.planner

import ir.metromax.model.AppLanguage
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceNamesTest {
    private val ahang = Station(1, "آهنگ", "Ahang", 35.7, 51.4)
    private val azadi = Station(2, "آزادی", "Azadi", 35.71, 51.41)
    private val twinA = Station(3, "تقاطع", "Twin", 35.72, 51.42)
    private val twinB = Station(4, "تقاطع", "Twin", 35.73, 51.43)
    private val network = MetroNetwork(
        listOf(Line("1", "1", "خط ۱", "Line 1", 0xFF000000)),
        listOf(ahang, azadi, twinA, twinB),
        listOf(Route("1a", "1", "آهنگ", "Ahang", listOf(1, 2))),
    )

    @Test
    fun stationPlaceFollowsTheLanguage() {
        val place = Place("Ahang", 35.7, 51.4, 1)
        assertEquals("آهنگ", PlaceNames.shown(place, network, AppLanguage.PERSIAN))
        assertEquals("Ahang", PlaceNames.shown(place, network, AppLanguage.ENGLISH))
        assertEquals("آهنگ", PlaceNames.relocalize(place, network, AppLanguage.PERSIAN).name)
    }

    @Test
    fun aPointKeepsItsStoredLabel() {
        val point = Place("Ahang", 35.7, 51.4)
        assertEquals("Ahang", PlaceNames.shown(point, network, AppLanguage.PERSIAN))
        assertEquals(point, PlaceNames.relocalize(point, network, AppLanguage.PERSIAN))
    }

    @Test
    fun uniqueWalkNamesSwitchLanguageAndDuplicatesStay() {
        assertEquals("آهنگ", PlaceNames.walkLabel("Ahang", network, AppLanguage.PERSIAN))
        assertEquals("Ahang", PlaceNames.walkLabel("آهنگ", network, AppLanguage.ENGLISH))
        assertEquals("Twin", PlaceNames.walkLabel("Twin", network, AppLanguage.PERSIAN))
        assertEquals("خانه", PlaceNames.walkLabel("خانه", network, AppLanguage.ENGLISH))
        val aliased = MetroNetwork(
            network.lines, network.stations, network.routes,
            searchAliases = mapOf(1 to listOf("Old Ahang")),
        )
        assertEquals("Ahang", PlaceNames.walkLabel("Old Ahang", aliased, AppLanguage.ENGLISH))
    }

    @Test
    fun plannedWalksAreRewrittenWithoutChangingStations() {
        val way = PlannedWay(
            listOf(
                Leg.Walk("Ahang", "Azadi", 80, 60),
                Leg.Ride("1", listOf(1, 2), 30, 90),
            )
        )
        val fa = PlaceNames.relocalize(way, network, AppLanguage.PERSIAN)
        val walk = fa.legs[0] as Leg.Walk
        assertEquals("آهنگ", walk.from)
        assertEquals("آزادی", walk.to)
        assertEquals(listOf(1, 2), (fa.legs[1] as Leg.Ride).stations)
    }
}
