package ir.metromax.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.cos

/** Municipal boundaries used to identify a city without interpreting the map's pan rectangle as a city limit. */
internal class CityRegions(private val regions: Map<City, List<List<BoundarySegment>>>) {
    /** A fix near a border is ambiguous if its accuracy circle reaches either side. */
    fun cityAt(fix: GpsFix, now: Long): City? {
        if (now - fix.timeMillis !in 0..RecentFix.MAX_AGE_MS ||
            fix.accuracyM !in 0f..RecentFix.MAX_ACCURACY_M ||
            fix.lat !in -90.0..90.0 || fix.lon !in -180.0..180.0
        ) return null
        val metresPerLon = METERS_PER_DEGREE_LAT * cos(Math.toRadians(fix.lat))
        return regions.entries.singleOrNull { (_, boundaries) ->
            boundaries.any { boundary ->
                boundary.count { it.crossesEastOf(fix) } % 2 == 1 &&
                        boundary.none { it.touches(fix, metresPerLon) }
            }
        }?.key
    }

    /** Reports an outside position only when its uncertainty does not reach a metro city. */
    fun isOutside(fix: GpsFix): Boolean {
        if (fix.lat !in -90.0..90.0 || fix.lon !in -180.0..180.0) return false
        val metresPerLon = METERS_PER_DEGREE_LAT * cos(Math.toRadians(fix.lat))
        return regions.values.flatten().none { boundary ->
            boundary.count { it.crossesEastOf(fix) } % 2 == 1 || boundary.any {
                it.touches(
                    fix,
                    metresPerLon
                )
            }
        }
    }

    companion object {
        private const val COORDINATE_SCALE = 100_000.0
        private val names = mapOf(
            City.TEHRAN to setOf("شهر تهران", "کرج", "تجریش", "شهر ری"),
            City.MASHHAD to setOf("شهر مشهد"),
            City.ISFAHAN to setOf("اصفهان"),
            City.SHIRAZ to setOf("شیراز"),
            City.TABRIZ to setOf("شهر تبریز"),
        )

        /** Reads the existing municipal ways. A boundary with unmatched ends is unsafe to use for containment. */
        fun read(assetText: (City) -> String): CityRegions =
            CityRegions(City.entries.associateWith { city ->
                val items =
                    Json.parseToJsonElement(assetText(city)).jsonObject.getValue("items").jsonArray
                items.map { it.jsonObject }.filter {
                    it.getValue("k").jsonPrimitive.content == "city" &&
                            it.getValue("n").jsonPrimitive.content in names.getValue(city)
                }.map { item ->
                    val ways = item.getValue("w").jsonArray.map { way ->
                        val coordinates = way.jsonArray.map { it.jsonPrimitive.int }
                        require(coordinates.size >= 4 && coordinates.size % 2 == 0)
                        var latitude = 0
                        var longitude = 0
                        coordinates.chunked(2).map { (lat, lon) ->
                            latitude += lat
                            longitude += lon
                            BoundaryPoint(latitude / COORDINATE_SCALE, longitude / COORDINATE_SCALE)
                        }
                    }
                    require(ways.flatMap { listOf(it.first(), it.last()) }.groupingBy { it }
                        .eachCount().values.all { it % 2 == 0 })
                    ways.flatMap { it.zipWithNext(::BoundarySegment) }
                }.also { require(it.size == names.getValue(city).size) }
            })
    }
}

internal data class BoundaryPoint(val lat: Double, val lon: Double)

/** A directed pair from the boundary asset. Direction does not affect the crossing rule. */
internal data class BoundarySegment(val a: BoundaryPoint, val b: BoundaryPoint) {
    /** Counts an eastward ray crossing while counting shared vertices only once. */
    fun crossesEastOf(fix: GpsFix): Boolean =
        (a.lat > fix.lat) != (b.lat > fix.lat) && fix.lon < a.lon + (b.lon - a.lon) * (fix.lat - a.lat) / (b.lat - a.lat)

    /** Tests the closest point of this segment against the receiver's reported accuracy. */
    fun touches(fix: GpsFix, metresPerLon: Double): Boolean {
        val x = (a.lon - fix.lon) * metresPerLon
        val y = (a.lat - fix.lat) * METERS_PER_DEGREE_LAT
        val dx = (b.lon - a.lon) * metresPerLon
        val dy = (b.lat - a.lat) * METERS_PER_DEGREE_LAT
        val lengthSquared = dx * dx + dy * dy
        val t =
            if (lengthSquared > 0) (-(x * dx + y * dy) / lengthSquared).coerceIn(0.0, 1.0) else 0.0
        val nearestX = x + t * dx
        val nearestY = y + t * dy
        return nearestX * nearestX + nearestY * nearestY <= fix.accuracyM.toDouble() * fix.accuracyM
    }
}
