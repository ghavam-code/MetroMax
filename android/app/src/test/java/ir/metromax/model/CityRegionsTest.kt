package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.zip.InflaterInputStream

/** Covers the shipping boundaries and ambiguity from an accuracy circle reaching a city edge. */
class CityRegionsTest {
    private val now = 123_000L

    @Test
    fun shipped_boundaries_recognize_supported_cities_only() {
        val repo = File(System.getProperty("metromax.repo") ?: "../..")
        val assets = File(repo, "android/app/src/main/assets")
        val regions = CityRegions.read { city ->
            InflaterInputStream(File(assets, city.map.bordersAsset).inputStream()).bufferedReader(
                Charsets.UTF_8
            ).use { it.readText() }
        }
        City.entries.forEach { city ->
            assertEquals(
                city,
                regions.cityAt(GpsFix(now, city.map.lat0, city.map.lon0, 20f), now)
            )
        }
        assertEquals(City.TEHRAN, regions.cityAt(GpsFix(now, 35.835, 50.993, 20f), now))
        assertNull(regions.cityAt(GpsFix(now, 34.6416, 50.8746, 20f), now))
        assertNull(regions.cityAt(GpsFix(now, 35.98, 51.60, 20f), now))
    }

    @Test
    fun ignores_stale_inaccurate_future_and_border_fixes() {
        val ring = listOf(
            BoundaryPoint(0.0, 0.0), BoundaryPoint(0.0, 1.0), BoundaryPoint(1.0, 1.0),
            BoundaryPoint(1.0, 0.0), BoundaryPoint(0.0, 0.0)
        )
        val regions = CityRegions(mapOf(City.TEHRAN to listOf(ring.zipWithNext(::BoundarySegment))))
        val fix = GpsFix(now, 0.5, 0.5, 20f)
        assertEquals(City.TEHRAN, regions.cityAt(fix, now))
        org.junit.Assert.assertFalse(regions.isOutside(fix))
        org.junit.Assert.assertFalse(regions.isOutside(fix.copy(lon = 0.00005)))
        org.junit.Assert.assertTrue(regions.isOutside(fix.copy(lon = 1.1)))
        assertNull(regions.cityAt(fix.copy(lon = 0.00005), now))
        assertNull(regions.cityAt(fix.copy(accuracyM = 151f), now))
        assertNull(regions.cityAt(fix.copy(timeMillis = now + 1), now))
        assertNull(regions.cityAt(fix.copy(timeMillis = now - RecentFix.MAX_AGE_MS - 1), now))
    }
}
