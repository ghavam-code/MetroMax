package ir.metromax.schedule

import ir.metromax.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DateDisplayTest {
    private val day = LocalDate.of(2026, 12, 23)

    @Test
    fun persianKeepsTheJalaliDay() {
        assertEquals("2 دی 1405", DateDisplay.date(day, AppLanguage.PERSIAN))
    }

    @Test
    fun englishUsesTheGregorianDayInBritishOrder() {
        assertEquals("23 December 2026", DateDisplay.date(day, AppLanguage.ENGLISH))
        assertEquals("23 Dec 2026 09:45:08", DateDisplay.dateTime(day, "09:45:08", AppLanguage.ENGLISH))
    }
}
