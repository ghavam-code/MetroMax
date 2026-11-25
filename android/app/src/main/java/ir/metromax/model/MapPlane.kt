package ir.metromax.model

import kotlin.math.cos

/**
 * The plane the geographic map is drawn on: metres east (x) and south (y) of the chosen city's middle
 * ([CityMap.lat0]/[CityMap.lon0]), so distances are true in that city (one plane for all of Iran would squeeze Shiraz
 * by 7 %). The street map files are packed on the same plane (tools/metro_tools/basemap.py `xy`).
 *
 * One city at a time: [use] is called when the reference data of a city is built, before any of its map is drawn.
 */
object MapPlane {
    @Volatile
    private var origin = Origin(City.Default)

    val city: City get() = origin.city

    fun use(city: City) {
        if (origin.city != city) origin = Origin(city)
    }

    /** Latitude / longitude -> (x, y) metres on the current city's plane. */
    fun x(lon: Double): Double = origin.let { (lon - it.lon0) * it.kx }
    fun y(lat: Double): Double = origin.let { -(lat - it.lat0) * METERS_PER_DEGREE_LAT }
    fun lat(y: Double): Double = origin.lat0 - y / METERS_PER_DEGREE_LAT
    fun lon(x: Double): Double = origin.let { it.lon0 + x / it.kx }

    private class Origin(val city: City) {
        val lat0 = city.map.lat0
        val lon0 = city.map.lon0
        val kx = METERS_PER_DEGREE_LAT * cos(Math.toRadians(lat0))
    }
}
