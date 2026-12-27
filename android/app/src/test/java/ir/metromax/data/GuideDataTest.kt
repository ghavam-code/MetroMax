package ir.metromax.data

import ir.metromax.data.guide.AttractionCategory
import ir.metromax.data.guide.GuideData
import ir.metromax.data.shops.ShopEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.time.LocalTime

class GuideDataTest {
    private val main = File(System.getProperty("metromax.repo") ?: "../..", "android/app/src/main")

    @Test
    fun everyPlaceIsAtARealStationWithAKnownCategory() {
        val data = Json.decodeFromString(
            GuideData.serializer(),
            File(main, "assets/guide/attractions.json").readText()
        )
        val ids = DriverManager.getConnection(
            "jdbc:sqlite:" + File(
                main,
                "assets/database/metro.db"
            ).path
        ).use { c ->
            c.createStatement().executeQuery("SELECT id FROM station")
                .let { rs -> buildSet { while (rs.next()) add(rs.getInt(1)) } }
        }
        val unknownStations = data.places.filter { it.s !in ids }.map { it.n }
        assertEquals(emptyList<String>(), unknownStations)
        val unknownCategories =
            data.places.filter { it.category == AttractionCategory.OTHER && it.c != "other" }
                .map { it.n }
        assertEquals(emptyList<String>(), unknownCategories)
        assertTrue(data.places.all { p -> p.src.all { it.toString() in data.sources } })
    }

    @Test
    fun previousMetroGuideAndFacilitiesStayAndPoiRowsAreUnique() {
        val data = Json.decodeFromString(
            GuideData.serializer(),
            File(main, "assets/guide/attractions.json").readText()
        )
        val original = data.places.filter { it.src != "z" }
        val added = data.places.filter { it.src == "z" }
        assertEquals(626, original.size)
        assertTrue(original.any { it.n == "بازار سنتی تجریش" && it.d.isNotBlank() && it.nEn.isNotBlank() })
        assertEquals(121, data.facilities.size)
        assertTrue(added.isNotEmpty())
        assertTrue(added.all { place ->
            val metres = place.m
            place.nEn.isNotBlank() && place.d.isBlank() && metres != null && metres < 500
        })
        val keys = added.map { it.s to (it.poi ?: -1) }
        assertEquals(keys.size, keys.toSet().size)
        val sameStationNames = added.groupBy { it.s to it.n }.filter { it.value.size > 1 }
        assertEquals(emptyMap<Pair<Int, String>, List<*>>(), sameStationNames)
        assertTrue(data.brtLogical.isNotEmpty())
        assertEquals(105427, data.logicalOf(105429))
        assertEquals(105427, data.logicalOf(105427))
        assertTrue(added.any { it.poi == 0 })
        val otherCity = original.filter { it.s in 1001..4999 }
        assertTrue(otherCity.isEmpty() || otherCity.all { it.src != "z" })
        val brtPlaces = added.filter { it.s >= 100_000 }
        assertTrue(brtPlaces.isNotEmpty())
        assertTrue(brtPlaces.all { data.logicalOf(it.s) == it.s })
        val metroAdded = added.filter { it.s < 100_000 }
        assertTrue(metroAdded.isNotEmpty())
        val both = added.groupBy { it.poi }.filter { it.value.map { p -> p.s >= 100_000 }.toSet().size == 2 }
        assertTrue(both.isNotEmpty())
    }

    @Test
    fun openingHoursAcrossMidnight() {
        val late = ShopEntity(
            stationId = 1,
            name = "x",
            category = "food",
            opensMin = 18 * 60,
            closesMin = 2 * 60,
            ownerDevice = ""
        )
        assertTrue(late.isOpenAt(LocalTime.of(23, 30)))
        assertTrue(late.isOpenAt(LocalTime.of(1, 0)))
        assertFalse(late.isOpenAt(LocalTime.of(12, 0)))
    }
}
