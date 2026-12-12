package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import ir.metromax.data.reference.GeoTrackEntity
import ir.metromax.data.reference.LineEntity
import ir.metromax.data.reference.MetaEntity
import ir.metromax.data.reference.ReferenceBuilder
import ir.metromax.data.reference.ReferenceRows
import ir.metromax.data.reference.RouteEntity
import ir.metromax.data.reference.RouteStopEntity
import ir.metromax.data.reference.StationEntity
import ir.metromax.data.reference.TtPatternEntity
import ir.metromax.data.reference.TtPatternStopEntity
import ir.metromax.data.reference.TtTripEntity
import ir.metromax.model.City
import ir.metromax.schedule.DayType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * Every city's map works the same way (one map, the city only changes its [City.map] settings): for each city the
 * shipped data gives a network whose stations all lie inside its box, real courses between them, its street map and
 * border files, a view that fits, pans and zooms within the box, and trains running at noon on its timetable.
 * Skipped without the shipped reference database.
 */
class CityMapsTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")
    private val db = File(repo, "android/app/src/main/assets/database/metro.db")
    private val assets = File(repo, "android/app/src/main/assets")

    @Test
    fun two_reference_models_keep_independent_map_planes() {
        val rows = ReferenceRows(
            lines = emptyList(),
            stations = emptyList(),
            routes = emptyList(),
            routeStops = emptyList(),
            cellStations = emptyList(),
            neighborStations = emptyList(),
            meta = emptyList(),
            trackBends = emptyList(),
        )
        val tehran = ReferenceBuilder.build(rows, City.TEHRAN)
        val tehranGeometry = MapGeometry(tehran.network, tehran.mapPlane, geographic = true)
        val mashhad = ReferenceBuilder.build(rows, City.MASHHAD)
        val mashhadGeometry = MapGeometry(mashhad.network, mashhad.mapPlane, geographic = true)

        val tehranCenter = tehran.city.map
        val mashhadCenter = mashhad.city.map
        assertEquals(tehranCenter.lat0 to tehranCenter.lon0, tehranGeometry.unproject(Offset.Zero))
        assertEquals(
            mashhadCenter.lat0 to mashhadCenter.lon0,
            mashhadGeometry.unproject(Offset.Zero)
        )
        assertTrue(
            tehranGeometry.project(tehranCenter.lat0, tehranCenter.lon0).getDistance() < 0.01f
        )
        assertTrue(
            mashhadGeometry.project(mashhadCenter.lat0, mashhadCenter.lon0).getDistance() < 0.01f
        )
        assertTrue(
            mashhadGeometry.project(tehranCenter.lat0, tehranCenter.lon0).getDistance() > 100_000f
        )
    }

    @Test
    fun openingBoundsIgnoreUnopenedTracks() {
        val lines = listOf(
            ir.metromax.model.Line("open", "1", "Open", "Open", 0xFFFF0000),
            ir.metromax.model.Line("closed", "2", "Closed", "Closed", 0xFF000000),
        )
        val stations = listOf(
            ir.metromax.model.Station(1, "A", "", 32.60, 51.65),
            ir.metromax.model.Station(2, "B", "", 32.70, 51.66),
            ir.metromax.model.Station(3, "C", "", 32.69, 51.55),
        )
        val routes = listOf(
            ir.metromax.model.Route("a", "open", "", "", listOf(1, 2)),
            ir.metromax.model.Route("c", "closed", "", "", listOf(2, 3)),
        )
        val geometry = MapGeometry(
            ir.metromax.model.MetroNetwork(lines, stations, routes),
            ir.metromax.model.MapPlane(City.ISFAHAN),
            geographic = true,
            closedLines = setOf("closed"),
        )
        val opening = requireNotNull(geometry.openTrackBounds())
        assertTrue(opening.left <= geometry.points.getValue(1).x)
        assertEquals(geometry.points.getValue(2).x, opening.right, 0.01f)
        assertTrue(opening.left > geometry.bounds.left)
    }

    @Test
    fun every_city_has_a_working_map() {
        assumeTrue(db.exists())
        val rows = load()
        val size = Size(1080f, 2400f)
        for (city in City.entries) {
            val ref = ReferenceBuilder.build(rows, city)
            val metro = ref.metro
            assertTrue("${city.id}: has stations", metro.stations.isNotEmpty())

            // Every station inside the city's box (its streets and its pan limit).
            val m = city.map
            metro.stations.filter { it.lat != null && it.lon != null }.forEach { s ->
                assertTrue(
                    "${city.id}: ${s.nameFa} outside the box",
                    s.lat!! in m.south..m.north && s.lon!! in m.west..m.east
                )
            }

            // Its street map and border, in the assets.
            assertTrue(
                "${city.id}: no street map ${m.roadsAsset}",
                File(assets, m.roadsAsset).length() > 10_000
            )
            assertTrue(
                "${city.id}: no border ${m.bordersAsset}",
                File(assets, m.bordersAsset).length() > 100
            )

            // The map: geometry, a view that fits, every pan stays with its centre inside the city box.
            val geometry = MapGeometry(ref.network, ref.mapPlane, geographic = true)
            assertTrue("${city.id}: no points", geometry.points.isNotEmpty())
            val curved = geometry.segments.count { it.via.isNotEmpty() }
            assertTrue("${city.id}: no hop has a real course ($curved)", curved > 0)
            // The longest hops still drawn straight (OSM has them straight too, or nothing better: work/course_check.md).
            val straight = geometry.segments.filter { it.via.isEmpty() && !it.brt }
                .map { s ->
                    s to ((geometry.points[s.from] ?: Offset.Zero) - (geometry.points[s.to]
                        ?: Offset.Zero)).getDistance()
                }
                .sortedByDescending { it.second }
            straight.take(5)
                .forEach { (s, m) -> println("  ${city.id} straight: ${s.lineId} ${s.from}-${s.to} ${m.toInt()} m") }
            // Shahr-e Aftab - Imam Khomeini Airport runs over unopened Vavan: it must keep its real course.
            if (city == City.TEHRAN) assertTrue(
                "Parand drawn straight past Vavan",
                straight.none { (s, _) -> s.from == 124 && s.to == 125 })
            val nw = geometry.project(m.north, m.west)
            val se = geometry.project(m.south, m.east)
            val box = androidx.compose.ui.geometry.Rect(nw.x, nw.y, se.x, se.y)
            val bounds = unionOf(geometry.bounds, box)
            val scale = fitScale(geometry.bounds, size)
            assertTrue("${city.id}: no fit scale", scale > 0f)
            for (push in listOf(
                Offset(1e7f, 0f),
                Offset(-1e7f, 0f),
                Offset(0f, 1e7f),
                Offset(0f, -1e7f)
            )) {
                for (zoom in listOf(scale, scale * 8, scale * 60)) {
                    val o = clampView(push, zoom, size, bounds)
                    val centre = (Offset(size.width / 2, size.height / 2) - o) / zoom
                    assertTrue(
                        "${city.id}: the view's centre left the box ($centre)",
                        centre.x in bounds.left - 1..bounds.right + 1 && centre.y in bounds.top - 1..bounds.bottom + 1
                    )
                }
            }

            // Trains at noon on a weekday.
            assertTrue("${city.id}: no timetable", !ref.timetable.isEmpty)
            val trains = ref.timetable.positions(DayType.WEEKDAY, 12 * 3600)
            println("${city.id}: ${metro.stations.size} stations, $curved hops with a course, ${trains.size} trains at noon")
            assertTrue("${city.id}: no train at noon", trains.isNotEmpty())
        }
    }

    /**
     * Line 5 ends at Golshahr; Golshahr - Mamut - Hashtgerd is the Hashtgerd line (owner, Nov 2026) with its own
     * timetable, and line 5's express trains run on weekdays only.
     */
    @Test
    fun hashtgerd_is_its_own_line_and_line_5_has_express_trains() {
        assumeTrue(db.exists())
        val ref = ReferenceBuilder.build(load(), City.TEHRAN)
        val net = ref.network
        val branch = net.lineById.getValue("tehran-5g")
        assertTrue(branch.ref == "5G" && branch.color == 0xFFA93A33)
        val branchRoutes =
            net.routes.filter { it.lineId == "tehran-5g" }.map { it.stationIds }.toSet()
        assertTrue(
            "Hashtgerd line routes: $branchRoutes",
            branchRoutes == setOf(listOf(1, 2, 3), listOf(3, 2, 1))
        )
        net.routes.filter { it.lineId == "tehran-5" }.forEach { r ->
            assertTrue(
                "line 5 still reaches past Golshahr: ${r.stationIds}",
                1 !in r.stationIds && 2 !in r.stationIds && 3 in r.stationIds
            )
        }
        assertTrue(net.stationById.getValue(1).nameFa == "هشتگرد (شهید قاسم سلیمانی)")
        assertTrue(net.stationById.getValue(2).nameFa == "ماموت (شهید فخری زاده)")

        val branchDays =
            ref.timetable.patterns.filter { it.lineId == "tehran-5g" }.map { it.dayType }.toSet()
        assertTrue(
            "Hashtgerd timetable days: $branchDays",
            branchDays == setOf("weekday", "thursday", "friday")
        )
        val express = ref.timetable.patterns.filter { it.express }
        assertTrue("no express trains", express.isNotEmpty())
        assertTrue(express.all { it.lineId == "tehran-5" && it.dayType == "weekday" })
        // An express calls at fewer stations than its line's ordinary trains.
        val ordinary = ref.timetable.patterns.filter { it.lineId == "tehran-5" && !it.express }
            .maxOf { it.stops.size }
        assertTrue(express.all { it.stops.size < ordinary })
    }

    private fun load(): ReferenceRows =
        DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { c ->
            fun <T> rows(sql: String, map: (ResultSet) -> T): List<T> =
                c.createStatement().use { st ->
                    st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(map(rs)) } }
                }

            fun ResultSet.intOrNull(n: String) = getInt(n).takeUnless { wasNull() }
            fun ResultSet.doubleOrNull(n: String) = getDouble(n).takeUnless { wasNull() }
            ReferenceRows(
                lines = rows("SELECT * FROM line") {
                    LineEntity(
                        it.getString("id"),
                        it.getString("ref"),
                        it.getString("name_fa"),
                        it.getString("name_en"),
                        it.getString("color"),
                        it.getString("network"),
                        it.getInt("active")
                    )
                },
                stations = rows("SELECT * FROM station") {
                    StationEntity(
                        it.getInt("id"),
                        it.getString("name_fa"),
                        it.getString("name_en"),
                        it.doubleOrNull("lat"),
                        it.doubleOrNull("lon"),
                        it.intOrNull("underground"),
                        it.doubleOrNull("map_x"),
                        it.doubleOrNull("map_y"),
                        it.getInt("surface"),
                        it.getInt("active")
                    )
                },
                routes = rows("SELECT * FROM route") {
                    RouteEntity(
                        it.getString("id"),
                        it.getString("line_id"),
                        it.getString("name_fa"),
                        it.getString("name_en")
                    )
                },
                routeStops = rows("SELECT * FROM route_stop") {
                    RouteStopEntity(
                        it.getString("route_id"),
                        it.getInt("seq"),
                        it.getInt("station_id"),
                        it.getInt("service")
                    )
                },
                cellStations = emptyList(),
                neighborStations = emptyList(),
                meta = rows("SELECT * FROM meta") {
                    MetaEntity(
                        it.getString("key"),
                        it.getString("value")
                    )
                },
                trackBends = emptyList(),
                ttPatterns = rows("SELECT * FROM tt_pattern") {
                    TtPatternEntity(
                        it.getInt("id"),
                        it.getString("route_id"),
                        it.getString("day_type"),
                        it.getInt("express")
                    )
                },
                ttPatternStops = rows("SELECT * FROM tt_pattern_stop") {
                    TtPatternStopEntity(
                        it.getInt(
                            "pattern_id"
                        ), it.getInt("seq"), it.getInt("station_id"), it.getInt("offset_s")
                    )
                },
                ttTrips = rows("SELECT * FROM tt_trip") {
                    TtTripEntity(
                        it.getInt("pattern_id"),
                        it.getInt("trip_no"),
                        it.getInt("start_s")
                    )
                },
                geoTracks = rows("SELECT * FROM geo_track") {
                    GeoTrackEntity(
                        it.getString("line_id"),
                        it.getInt("station_a"),
                        it.getInt("station_b"),
                        it.getInt("seq"),
                        it.getDouble("lat"),
                        it.getDouble("lon")
                    )
                },
            )
        }
}
