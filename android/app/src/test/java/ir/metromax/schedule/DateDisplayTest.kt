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

    @Test
    fun englishKeepsYearBoundaryAndLeapDay() {
        assertEquals("1 January 2027", DateDisplay.date(LocalDate.of(2027, 1, 1), AppLanguage.ENGLISH))
        assertEquals("31 December 2026", DateDisplay.date(LocalDate.of(2026, 12, 31), AppLanguage.ENGLISH))
        assertEquals("29 February 2028", DateDisplay.date(LocalDate.of(2028, 2, 29), AppLanguage.ENGLISH))
        assertEquals("20 March 2026", DateDisplay.date(LocalDate.of(2026, 3, 20), AppLanguage.ENGLISH))
    }

    @Test
    fun persianKeepsTheJalaliYearBoundary() {
        assertEquals("1 فروردین 1405", DateDisplay.date(LocalDate.of(2026, 3, 21), AppLanguage.PERSIAN))
    }

    @Test
    fun englishShowsTheGregorianSpanOfTheSameJalaliYear() {
        assertEquals("1405", DateDisplay.jalaliYearRange(1405, AppLanguage.PERSIAN))
        assertEquals("21 Mar 2026 – 20 Mar 2027", DateDisplay.jalaliYearRange(1405, AppLanguage.ENGLISH))
    }

    @Test
    fun englishChartMonthKeepsTheIranianBucketAsAGregorianSpan() {
        assertEquals("فروردین", DateDisplay.jalaliMonthChart(1405, 1, AppLanguage.PERSIAN))
        assertEquals("Mar–Apr", DateDisplay.jalaliMonthChart(1405, 1, AppLanguage.ENGLISH))
        assertEquals("فروردین", DateDisplay.jalaliMonthName(1405, 1, AppLanguage.PERSIAN))
        assertEquals("21 Mar–20 Apr", DateDisplay.jalaliMonthName(1405, 1, AppLanguage.ENGLISH))
    }
}
