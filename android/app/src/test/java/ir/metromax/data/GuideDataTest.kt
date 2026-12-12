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
