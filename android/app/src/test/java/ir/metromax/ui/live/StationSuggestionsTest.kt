package ir.metromax.ui.live

import ir.metromax.model.MetroNetwork
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Check search ranking independently of the keyboard, database and map renderer. */
class StationSuggestionsTest {
    private val network = MetroNetwork(
        emptyList(), listOf(
            Station(65, "سعدی", "Sa'di", null, null),
            Station(2, "میدان آزادی", "Azadi Square", null, null),
            Station(3, "آزادی", "Azadi", null, null),
            Station(4, "دروازه دولت", "Darvazeh Dowlat", null, null),
            Station(5, "تجریش", "Tajrish", null, null),
        ), emptyList()
    )
    private val index = StationSuggestions(
        network,
        mapOf(2 to SearchPoint("", 30.0, 0.0), 3 to SearchPoint("", 10.0, 0.0)),
        listOf(SearchPoint("محوطه", 12.0, 0.0)),
        listOf(65 to "مسجد کوچک لاله‌زار", 65 to "مسجد لاله‌زار", 99 to "لاله‌زار")
    )

    private fun search(q: String) = index.find(q, emptyList())

    @Test
    fun initialListPrefersPinsAndSkipsUnknownIds() {
        val hits = index.find("", listOf(99, 65, 65, 4))
        assertEquals(network.stations.size, hits.size)
        assertEquals(network.stationById.keys, hits.map { it.station.id }.toSet())
        assertEquals(search(""), search("  "))
        assertEquals(listOf(65, 4), hits.take(2).map { it.station.id })
    }

    @Test
    fun streetMatchesAreNotReportedAsGeographicDistances() {
        val result = search("خیابان لاله زار").single()
        assertEquals(65, result.station.id)
        assertEquals("مسجد لاله‌زار", result.landmark)
        assertNull(result.area)
    }

    @Test
    fun normalizesPersianAndEnglish() {
        assertEquals(65, search("سعدي").first().station.id)
        assertEquals(65, search("sadi").first().station.id)
        assertEquals(3, search("ازادی").first().station.id)
        assertEquals(4, search("دروازه د").first().station.id)
    }

    @Test
    fun ranksByDistanceOnlyForLocatedStations() {
        assertEquals(listOf(3, 2), search("محله محوطه").map { it.station.id })
    }

    @Test
    fun incompleteAreaAndFullStationName() {
        assertEquals("محوطه", search("محوط").first().area)
        assertEquals(2, search("میدان آزادی").first().station.id)
    }

    @Test
    fun typoAndMissingLetter() {
        assertEquals(5, search("تجریس").first().station.id)
        assertEquals(5, search("تجرش").first().station.id)
        assertTrue(search("ناموجود").isEmpty())
    }

    @Test
    fun formerEnglishNameFindsTheStationOnce() {
        val aliased = MetroNetwork(
            emptyList(),
            listOf(Station(5149, "پله سوم", "Pelleh-ye Sevvom", null, null)),
            emptyList(),
            searchAliases = mapOf(5149 to listOf("Third Step")),
        )
        val finder = StationSuggestions(aliased, emptyMap(), emptyList(), emptyList())
        val hits = finder.find("Third Step", emptyList())
        assertEquals(1, hits.size)
        assertEquals(5149, hits.single().station.id)
    }
}
