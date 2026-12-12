package ir.metromax.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class IranHolidaysTest {
    @Test
    fun jalaliConversion() {
        assertEquals(LocalDate.of(2026, 3, 21), JalaliDate(1405, 1, 1).toGregorian())
        assertEquals(LocalDate.of(2026, 11, 2), JalaliDate(1405, 8, 11).toGregorian())
        assertEquals(
            LocalDate.of(2025, 3, 20),
            JalaliDate(1403, 12, 30).toGregorian()
        )   // 1403 is leap
        assertEquals(LocalDate.of(2027, 3, 21), JalaliDate(1406, 1, 1).toGregorian())
        assertEquals(LocalDate.of(2029, 3, 20), JalaliDate(1408, 1, 1).toGregorian())
        assertEquals(JalaliDate(1405, 10, 2), JalaliDate.of(LocalDate.of(2026, 12, 23)))
        assertEquals(JalaliDate(1405, 12, 29), JalaliDate.of(LocalDate.of(2027, 3, 20)))
        // Round trip over several years.
        var d = LocalDate.of(2020, 1, 1)
        while (d.year < 2031) {
            assertEquals(d, JalaliDate.of(d).toGregorian())
            d = d.plusDays(1)
        }
    }

    @Test
    fun officialHolidaysOf1405() {
        val holidays = listOf(
            LocalDate.of(2026, 3, 21),
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 4, 2),   // Nowruz, 12-13 Farvardin
            LocalDate.of(2026, 6, 24),
            LocalDate.of(2026, 6, 25),                             // Tasua, Ashura
            LocalDate.of(
                2026,
                12,
                23
            ),                                                       // 2 Dey
            LocalDate.of(
                2027,
                1,
                6
            ),                                                         // 16 Dey, Mab'ath
            LocalDate.of(
                2027,
                2,
                11
            ),                                                        // 22 Bahman
            LocalDate.of(2027, 3, 10),
            LocalDate.of(2027, 3, 11),                             // Eid al-Fitr
        )
        holidays.forEach { assertTrue(it.toString(), IranHolidays.isHoliday(it)) }
        // A computed Hijri calendar would put these a day early; the official list wins.
        assertFalse(IranHolidays.isHoliday(LocalDate.of(2026, 12, 22)))
        assertFalse(IranHolidays.isHoliday(LocalDate.of(2027, 3, 9)))
        assertFalse(IranHolidays.isHoliday(LocalDate.of(2026, 11, 2)))
    }

    @Test
    fun holidaysUseTheFridayTimetable() {
        assertEquals(DayType.FRIDAY, DayType.of(LocalDate.of(2026, 12, 23)))   // Wednesday holiday
        assertEquals(DayType.FRIDAY, DayType.of(LocalDate.of(2027, 2, 11)))    // Thursday holiday
        assertEquals(DayType.WEEKDAY, DayType.of(LocalDate.of(2026, 12, 22)))
    }

    @Test
    fun laterYearsFallBackToTheLunarRules() {
        assertTrue(IranHolidays.isHoliday(LocalDate.of(2027, 3, 22)))   // 2 Farvardin 1406
        assertTrue(IranHolidays.isHoliday(LocalDate.of(2027, 6, 15)))   // Ashura 1449 (Umm al-Qura)
    }
}
