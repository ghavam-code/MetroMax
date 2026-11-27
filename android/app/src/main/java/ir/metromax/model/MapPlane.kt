package ir.metromax.model

import kotlin.math.cos

/**
 * The plane the geographic map is drawn on: metres east (x) and south (y) of the chosen city's middle
 * ([CityMap.lat0]/[CityMap.lon0]), so distances are true in that city (one plane for all of Iran would squeeze Shiraz
 * by 7 %). The street map files are packed on the same plane (tools/metro_tools/basemap.py `xy`).
 *
 * Each reference snapshot keeps its own plane so maps of different cities can coexist.
 */
class MapPlane(val city: City) {
    private val lat0 = city.map.lat0
    private val lon0 = city.map.lon0
    private val metresPerDegreeLon = METERS_PER_DEGREE_LAT * cos(Math.toRadians(lat0))

    /** Projects longitude onto the eastward axis, in metres. */
    fun x(lon: Double): Double = (lon - lon0) * metresPerDegreeLon

    /** Projects latitude onto the southward axis, in metres. */
    fun y(lat: Double): Double = -(lat - lat0) * METERS_PER_DEGREE_LAT

    /** Recovers latitude from a distance south of this city's origin. */
    fun lat(y: Double): Double = lat0 - y / METERS_PER_DEGREE_LAT

    /** Recovers longitude from a distance east of this city's origin. */
    fun lon(x: Double): Double = lon0 + x / metresPerDegreeLon
}
