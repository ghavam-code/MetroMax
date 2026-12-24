package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun arabicLettersDigitsAndSpacesShareOneKey() {
        assertEquals(SearchText.normalize("آزادی"), SearchText.normalize("ازادي"))
        assertEquals("خط1", SearchText.normalize("خط ۱"))
        assertEquals("خط1", SearchText.normalize("خط 1"))
        assertEquals("azadisquare", SearchText.normalize("Azadi Square"))
        assertEquals("azadisquare", SearchText.normalize("Azadi-Square"))
    }

    @Test
    fun searchFindsAStationByEitherLanguage() {
        val network = MetroNetwork(
            lines = listOf(Line("l1", "1", "خط ۱", "Line 1", 0xFFFF0000)),
            stations = listOf(Station(1, "میدان آزادی", "Azadi Square", null, null)),
            routes = listOf(Route("r", "l1", "به سمت", "Towards", listOf(1))),
        )
        assertTrue(network.search("ازادی").any { it.id == 1 })
        assertTrue(network.search("Azadi Square").any { it.id == 1 })
        assertTrue(network.search("azadi").any { it.id == 1 })
    }

    @Test
    fun searchFindsAStationByAFormerEnglishName() {
        val network = MetroNetwork(
            lines = listOf(Line("l1", "1", "خط ۱", "Line 1", 0xFFFF0000)),
            stations = listOf(Station(5149, "پله سوم", "Pelleh-ye Sevvom", null, null)),
            routes = emptyList(),
            searchAliases = mapOf(5149 to listOf("Third Step")),
        )
        assertTrue(network.search("Third Step").any { it.id == 5149 })
        assertTrue(network.search("pelleh").any { it.id == 5149 })
        assertEquals(1, network.search("Step").size)
    }
}
