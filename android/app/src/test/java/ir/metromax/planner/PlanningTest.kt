package ir.metromax.planner

import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.schedule.LineTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TripPlannerTest {
    // Metro M: 1 - 2 - 3 - 4 along a street, 2 km apart. BRT B: 11 - 12 - 13 going north from a stop
    // 200 m from metro station 2. A far stop 14 is nowhere near anything.
    private val metro = Line("m", "1", "خط ۱", "M", 0xFFFF0000)
    private val brt = Line("b", "BRT1", "BRT ۱", "B", 0xFF0000FF, Line.BRT_NETWORK)
    private val stations = listOf(
        Station(1, "الف", "A", 35.7000, 51.4000),
        Station(2, "ب", "B", 35.7000, 51.4200),
        Station(3, "ج", "C", 35.7000, 51.4400),
        Station(4, "د", "D", 35.7000, 51.4600),
        Station(11, "بی‌آرتی ۱", "b1", 35.7018, 51.4200),
        Station(12, "بی‌آرتی ۲", "b2", 35.7100, 51.4200),
        Station(13, "بی‌آرتی ۳", "b3", 35.7200, 51.4200),
        Station(14, "دور", "far", 35.9000, 51.8000),
    )
    private val network = MetroNetwork(
        listOf(metro, brt), stations,
        listOf(
            Route("m-a", "m", "", "", listOf(1, 2, 3, 4)),
            Route("m-b", "m", "", "", listOf(4, 3, 2, 1)),
            Route("b-a", "b", "", "", listOf(11, 12, 13)),
            Route("b-b", "b", "", "", listOf(13, 12, 11)),
        ),
    )
    private val times =
        mapOf("b" to LineTiming("b", hopS = 100, headwayDayS = 240, headwayNightS = 240))
    private val planner = TripPlanner(network, times)
    private val noon = 12 * 3600

    private fun at(id: Int) =
        network.stationById.getValue(id).let { Place(it.nameFa, it.lat!!, it.lon!!, it.id) }

    @Test
    fun offlineTimelineKeepsIntermediateStationsAndWalkTime() {
        val way = PlannedWay(
            listOf(
                Leg.Walk("origin", "A", 60, 45),
                Leg.Ride("m", listOf(1, 2, 3), waitSeconds = 120, rideSeconds = 300),
                Leg.Ride("b", listOf(11, 12, 13), waitSeconds = 30, rideSeconds = 100),
            )
        )
        val result = ir.metromax.ui.trip.JourneyTimes.fromWay(network, way, noon)
        assertEquals(
            listOf(listOf(1, 2, 3), listOf(11, 12, 13)),
            result.legs.map { leg -> leg.stops.map { it.stationId } })
        assertEquals(noon + 165, result.legs.first().departS)
        assertEquals(noon + way.seconds, result.arriveS)
    }

    @Test
    fun metroWinsOnlyWhenTravelCostsTie() {
        val shared = MetroNetwork(
            listOf(brt, metro), stations,
            listOf(
                Route("bus", "b", "", "", listOf(1, 2)),
                Route("metro", "m", "", "", listOf(1, 2))
            )
        )

        fun chosen(busHop: Int): String {
            val config = PlannerConfig(defaultBrtWaitS = 150, defaultBrtHopS = busHop)
            return requireNotNull(
                TripPlanner(shared, config = config).plan(
                    at(1),
                    at(2),
                    noon
                )
            ).rides.single().lineId
        }
        assertEquals("m", chosen(135))
        assertEquals("b", chosen(134))
    }

    @Test
    fun metroOnlyIsOneRide() {
        val way = planner.plan(at(1), at(4), noon)!!
        val ride = way.legs.single() as Leg.Ride
        assertEquals(listOf(1, 2, 3, 4), ride.stations)
        assertEquals(150, ride.waitSeconds)
        assertEquals(3 * 135, ride.rideSeconds)
    }

    @Test
    fun walksFromTheMetroToABrtStopAndRidesOn() {
        val way = planner.plan(at(1), at(13), noon)!!
        assertEquals(listOf("Ride", "Walk", "Ride"), way.legs.map { it::class.simpleName })
        assertEquals(listOf(1, 2), (way.legs[0] as Leg.Ride).stations)
        assertEquals(listOf(11, 12, 13), (way.legs[2] as Leg.Ride).stations)
        val walk = way.legs[1] as Leg.Walk
        assertTrue(walk.meters in 150..250)
        assertEquals(
            120,
            (way.legs[2] as Leg.Ride).waitSeconds
        )           // half of a 4 min headway
    }

    @Test
    fun fromAndToAFreePointItWalksToTheNearestStops() {
        val home = Place("خانه", 35.7005, 51.4000)                       // ~55 m from station 1
        val shop = Place("مغازه", 35.7203, 51.4205)                      // ~60 m from BRT stop 13
        val way = planner.plan(home, shop, noon)!!
        assertEquals(
            listOf("Walk", "Ride", "Walk", "Ride", "Walk"),
            way.legs.map { it::class.simpleName })
        assertEquals("خانه", (way.legs.first() as Leg.Walk).from)
        assertEquals("مغازه", (way.legs.last() as Leg.Walk).to)
        assertTrue(way.seconds in 600..1500)
    }

    @Test
    fun brtUsesNightHeadwayEvenWithLegacyDaytimeHours() {
        val night = LineTiming("b", 100, 240, 240, firstS = 6 * 3600, lastS = 22 * 3600)
        val p = TripPlanner(network, mapOf("b" to night))
        assertNotNull(p.plan(at(1), at(13), 23 * 3600 + 1800))
        assertNotNull(p.plan(at(1), at(13), noon))
    }

    @Test
    fun nothingNearMeansNoWay() {
        assertNull(planner.plan(Place("وسط بیابان", 35.2, 51.0), at(1), noon))
    }

    @Test
    fun theQuickerOfTwoWaysIsChosen() {
        val way = planner.plan(at(1), at(3), noon)!!
        assertEquals(1, way.legs.size)
        assertTrue(abs(way.seconds - (150 + 2 * 135)) <= 1)
    }
}

class PlaceLinksTest {
    private fun found(text: String) = PlaceLinks.parse(text) as LinkResult.Found

    @Test
    fun googleMapsPinBeatsTheViewCentre() {
        val r =
            found("https://www.google.com/maps/place/Azadi+Tower/@35.7,51.3,17z/data=!3m1!4b1!4m6!3m5!1s0x1!8m2!3d35.6997!4d51.3380")
        assertEquals(35.6997, r.lat, 1e-6)
        assertEquals(51.3380, r.lon, 1e-6)
    }

    @Test
    fun googleMapsViewCentreWhenThatIsAll() {
        val r = found("https://www.google.com/maps/@35.7006,51.4012,15z")
        assertEquals(35.7006, r.lat, 1e-6)
        assertEquals(51.4012, r.lon, 1e-6)
    }

    @Test
    fun queryParametersAndGeoUris() {
        assertEquals(35.7, found("https://maps.google.com/?q=35.7,51.4").lat, 1e-6)
        val g = found("geo:0,0?q=35.7123,51.4123(Home)")
        assertEquals(35.7123, g.lat, 1e-6)
        assertEquals("Home", g.name)
        assertEquals(51.5, found("geo:35.7,51.5").lon, 1e-6)
        assertEquals(LinkResult.None, PlaceLinks.parse("geo:0,0?q=Tehran"))
    }

    @Test
    fun wazeNeshanBaladAndOpenStreetMap() {
        assertEquals(51.4, found("https://waze.com/ul?ll=35.7%2C51.4&navigate=yes").lon, 1e-6)
        val n = found("https://neshan.org/maps/metro/tehran#c35.680-51.413-9z-0p")
        assertEquals(35.680, n.lat, 1e-6)
        assertEquals(51.413, n.lon, 1e-6)
        assertEquals(
            51.4,
            found("https://balad.ir/location?latitude=35.7&longitude=51.4&zoom=16").lon,
            1e-6
        )
        assertEquals(35.75, found("https://www.openstreetmap.org/#map=17/35.75/51.45").lat, 1e-6)
    }

    @Test
    fun aNameBeforeTheLinkIsKeptAndShortLinksAreMarked() {
        val r = found("Burj Milad https://www.google.com/maps/@35.74,51.37,15z")
        assertEquals("Burj Milad", r.name)
        assertTrue(PlaceLinks.parse("https://maps.app.goo.gl/AbCd123") is LinkResult.Short)
        assertTrue(PlaceLinks.parse("برج میلاد https://nshn.ir/xYz") is LinkResult.Short)
        assertEquals(LinkResult.None, PlaceLinks.parse("https://example.com/page"))
    }

    @Test
    fun parseReadsPlacesAndMarksShortLinksWithoutTheNetworkResolver() {
        assertEquals(51.4012, found("35.7006, 51.4012").lon, 1e-6)
        assertTrue(PlaceLinks.parse("https://maps.app.goo.gl/AbCd123") is LinkResult.Short)
        assertTrue(PlaceLinks::class.java.methods.none { it.name == "resolve" })
    }

    @Test
    fun resolveRefusesAnythingButAnHttpsShortLinkWithoutOpeningTheNetwork() {
        assertNull(PlaceLinkResolve.resolve("http://maps.app.goo.gl/AbCd123"))
        assertNull(PlaceLinkResolve.resolve("https://example.com/page"))
        assertNull(PlaceLinkResolve.resolve("not a url"))
    }

    @Test
    fun plainCoordinatesAndNonsense() {
        assertEquals(51.4012, found("35.7006, 51.4012").lon, 1e-6)
        assertEquals(LinkResult.None, PlaceLinks.parse("سلام، حالتون چطوره؟"))
        assertEquals(LinkResult.None, PlaceLinks.parse("   "))
    }

    @Test
    fun geohashRoundTrip() {
        val alphabet = "0123456789bcdefghjkmnpqrstuvwxyz"
        fun encode(lat: Double, lon: Double, n: Int): String {
            var la = -90.0 to 90.0
            var lo = -180.0 to 180.0
            var even = true
            var bit = 0
            var ch = 0
            val sb = StringBuilder()
            while (sb.length < n) {
                if (even) {
                    val mid = (lo.first + lo.second) / 2
                    if (lon >= mid) {
                        ch = ch * 2 + 1; lo = mid to lo.second
                    } else {
                        ch *= 2; lo = lo.first to mid
                    }
                } else {
                    val mid = (la.first + la.second) / 2
                    if (lat >= mid) {
                        ch = ch * 2 + 1; la = mid to la.second
                    } else {
                        ch *= 2; la = la.first to mid
                    }
                }
                even = !even
                if (++bit == 5) {
                    sb.append(alphabet[ch]); bit = 0; ch = 0
                }
            }
            return sb.toString()
        }
        val (lat, lon) = PlaceLinks.geohash(encode(35.7006, 51.4012, 9))!!
        assertEquals(35.7006, lat, 1e-4)
        assertEquals(51.4012, lon, 1e-4)
        val w = found("https://waze.com/ul/h${encode(35.7006, 51.4012, 8)}")
        assertEquals(35.7006, w.lat, 1e-3)
    }
}
