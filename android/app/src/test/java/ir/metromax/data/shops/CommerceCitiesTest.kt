package ir.metromax.data.shops

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.City
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import org.junit.Assert.*
import org.junit.Test

/** Covers older sellers, all-lines vendors and isolation of listings between two city maps. */
class CommerceCitiesTest {
    private val tehran = Line("tehran-line", "1", "", "", 0, "متروی تهران")
    private val mashhad = Line("mashhad-line", "1", "", "", 0, "متروی مشهد")
    private val catalog = MetroCatalog(
        MetroNetwork(
            listOf(tehran, mashhad),
            listOf(Station(1, "", "", null, null), Station(1001, "", "", null, null)),
            listOf(
                Route("t", tehran.id, "", "", listOf(1)),
                Route("m", mashhad.id, "", "", listOf(1001))
            ),
        )
    )

    @Test
    fun infers_only_an_unambiguous_legacy_city() {
        assertEquals(City.TEHRAN, CommerceCities.resolve("", catalog, listOf(1)))
        assertEquals(
            City.MASHHAD,
            CommerceCities.resolve("", catalog, emptyList(), listOf(mashhad.id))
        )
        assertNull(CommerceCities.resolve("", catalog, listOf(1, 1001)))
        assertNull(CommerceCities.resolve("", catalog, listOf(1, 9999)))
        assertNull(CommerceCities.resolve("", catalog, emptyList()))
    }

    @Test
    fun stored_city_applies_even_without_lines_and_other_cities_cannot_be_submitted() {
        assertEquals(City.TEHRAN, CommerceCities.resolve(City.TEHRAN.id, catalog, emptyList()))
        assertNull(CommerceCities.resolve("unknown", catalog, listOf(1)))
        val map = catalog.cityNetwork(City.TEHRAN)
        assertTrue(CommerceCities.accepts(map, listOf(1), listOf(tehran.id)))
        assertFalse(CommerceCities.accepts(map, listOf(1001)))
        assertFalse(CommerceCities.accepts(map, emptyList(), listOf(mashhad.id)))
    }
}
