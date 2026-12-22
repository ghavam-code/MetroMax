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
}
