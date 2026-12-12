package ir.metromax.data.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenNetworkTest {
    private fun line(id: String, active: Int) = LineEntity(
        id = id,
        ref = id,
        nameFa = id,
        nameEn = id,
        color = "#000000",
        network = "متروی تهران",
        active = active
    )

    private fun station(id: Int, active: Int, surface: Int = 0) = StationEntity(
        id = id,
        nameFa = "s$id",
        nameEn = "s$id",
        lat = 35.7,
        lon = 51.4,
        underground = null,
        mapX = null,
        mapY = null,
        surface = surface,
        active = active,
    )

    private fun route(id: String, line: String) =
        RouteEntity(id = id, lineId = line, nameFa = id, nameEn = id)

    private fun stop(route: String, seq: Int, station: Int) =
        RouteStopEntity(routeId = route, seq = seq, stationId = station, service = 1)

    private fun rows(
        lines: List<LineEntity>,
        stations: List<StationEntity>,
        routes: List<RouteEntity>,
        stops: List<RouteStopEntity>,
    ) = ReferenceRows(
        lines,
        stations,
        routes,
        stops,
        emptyList(),
        emptyList(),
        emptyList(),
        emptyList()
    )

    @Test
    fun a_closed_line_and_its_stations_are_left_out_of_the_app() {
        val data = ReferenceBuilder.build(
            rows(
                lines = listOf(line("tehran-1", 1), line("tehran-5", 0)),
                stations = listOf(
                    station(1, active = 1),
                    station(2, active = 1),
                    station(10, active = 0),
                    station(13, active = 1)
                ),
                routes = listOf(route("r1", "tehran-1"), route("r5", "tehran-5")),
                stops = listOf(
                    stop("r1", 1, 1),
                    stop("r1", 2, 2),
                    stop("r5", 1, 10),
                    stop("r5", 2, 13)
                ),
            )
        )
        assertEquals(listOf("tehran-1"), data.network.lines.map { it.id })
        assertEquals(setOf(1, 2, 13), data.network.stations.map { it.id }.toSet())
        assertEquals(listOf("r1"), data.network.routes.map { it.id })
        assertFalse(data.network.routes.any { it.stopIds.contains(10) })
    }

    @Test
    fun a_station_on_a_closed_line_but_open_elsewhere_stays() {
        val data = ReferenceBuilder.build(
            rows(
                lines = listOf(line("tehran-2", 1), line("tehran-5", 0)),
                stations = listOf(station(13, active = 1, surface = 1)),
                routes = listOf(route("r2", "tehran-2"), route("r5", "tehran-5")),
                stops = listOf(stop("r2", 1, 13), stop("r5", 1, 13)),
            )
        )
        assertEquals(listOf(13), data.network.stations.map { it.id })
        assertTrue(data.network.stations.single().surface)
    }

    @Test
    fun closed_lines_are_kept_for_the_map_only() {
        val data = ReferenceBuilder.build(
            rows(
                lines = listOf(line("tehran-1", 1), line("karaj-2", 0)),
                stations = listOf(
                    station(1, active = 1),
                    station(200, active = 0),
                    station(201, active = 0)
                ),
                routes = listOf(route("r1", "tehran-1"), route("k2", "karaj-2")),
                stops = listOf(stop("r1", 1, 1), stop("k2", 1, 200), stop("k2", 2, 201)),
            )
        )
        // nothing a ride, a route or a search uses knows the closed line ...
        assertEquals(listOf(1), data.network.stations.map { it.id })
        assertEquals(listOf(1), data.metro.stations.map { it.id })
        assertFalse(data.network.stationById.containsKey(200))
        // ... but the map can draw it
        assertEquals(setOf(200, 201), data.closed!!.stations.map { it.id }.toSet())
        assertEquals(
            setOf(1, 200, 201),
            data.network.withClosed(data.closed!!).stations.map { it.id }.toSet()
        )
    }
}
