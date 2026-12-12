package ir.metromax.data.reference

import ir.metromax.engine.ReplayTest
import ir.metromax.history.Collections
import ir.metromax.model.City
import ir.metromax.model.TransitMode
import ir.metromax.ui.medals.LineMedals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What does not change with the city chosen is built from every city (on the database shipped in the app). */
class MetroCatalogTest {
    private val catalog = ReferenceBuilder.catalog(ReplayTest().shippedRows())

    @Test
    fun every_metro_line_of_every_city_has_a_medal_and_no_bus_line_is_there() {
        val lines = catalog.network.lines
        assertEquals(18, lines.size)
        assertTrue(lines.all { it.mode == TransitMode.METRO })
        assertEquals(
            emptyList<String>(),
            lines.filter { LineMedals.of(it.id) == null }.map { it.id })
        assertEquals(City.TEHRAN, catalog.cityOf("karaj-2"))
    }

    @Test
    fun the_medals_are_the_same_whatever_city_is_chosen() {
        val inMashhad = Collections.of(catalog, emptySet(), setOf("tehran-1"), City.MASHHAD)
        val inTehran = Collections.of(catalog, emptySet(), setOf("tehran-1"), City.TEHRAN)
        assertEquals(City.entries.toList(), inMashhad.cities.map { it.city })
        assertEquals(inTehran.cities, inMashhad.cities)
        assertEquals(
            listOf("tehran-1"),
            inMashhad.earned(inMashhad.cities.first()).map { it.line.id })
    }
}
