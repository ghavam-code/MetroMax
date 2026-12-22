package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayNamesTest {
    private val both = Station(1, "آزادی", "Azadi", null, null)
    private val faOnly = Station(2, "ایستگاه", "", null, null)
    private val enOnly = Station(3, "", "Only English", null, null)

    @Test
    fun persianPrefersPersianThenEnglish() {
        assertEquals("آزادی", DisplayNames.station(both, AppLanguage.PERSIAN))
        assertEquals("ایستگاه", DisplayNames.station(faOnly, AppLanguage.PERSIAN))
        assertEquals("Only English", DisplayNames.station(enOnly, AppLanguage.PERSIAN))
    }

    @Test
    fun englishPrefersEnglishThenPersianAndNeverInvents() {
        assertEquals("Azadi", DisplayNames.station(both, AppLanguage.ENGLISH))
        assertEquals("ایستگاه", DisplayNames.station(faOnly, AppLanguage.ENGLISH))
        assertEquals("Only English", DisplayNames.station(enOnly, AppLanguage.ENGLISH))
    }

    @Test
    fun secondaryIsHiddenWhenBlankOrSame() {
        assertEquals("Azadi", DisplayNames.stationSecondary(both, AppLanguage.PERSIAN))
        assertEquals("آزادی", DisplayNames.stationSecondary(both, AppLanguage.ENGLISH))
        assertNull(DisplayNames.stationSecondary(faOnly, AppLanguage.PERSIAN))
        assertNull(DisplayNames.secondary("Azadi", "Azadi"))
    }

    @Test
    fun cityUsesTheEnglishName() {
        assertEquals("تهران و کرج", DisplayNames.city(City.TEHRAN, AppLanguage.PERSIAN))
        assertEquals("Tehran and Karaj", DisplayNames.city(City.TEHRAN, AppLanguage.ENGLISH))
    }

    @Test
    fun blankAndWhitespaceNamesUseThePlaceholder() {
        val empty = Station(1, "", "", null, null)
        val spaces = Station(2, "  ", "\t", null, null)
        assertEquals("Unknown station", DisplayNames.station(empty, AppLanguage.ENGLISH, "Unknown station"))
        assertEquals("ایستگاه نامشخص", DisplayNames.station(spaces, AppLanguage.PERSIAN, "ایستگاه نامشخص"))
        assertEquals("", DisplayNames.station(empty, AppLanguage.ENGLISH))
        val line = Line("x", "1", " ", "", 0)
        val route = Route("r", "x", "", "  ", emptyList())
        assertEquals("Unknown line", DisplayNames.line(line, AppLanguage.ENGLISH, "Unknown line"))
        assertEquals("مسیر نامشخص", DisplayNames.route(route, AppLanguage.PERSIAN, "مسیر نامشخص"))
    }
}
