package ir.metromax.schedule

import ir.metromax.model.AppLanguage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * User-facing calendar labels. Stored dates stay as they are; Persian shows the Solar Hijri day
 * and English shows the same day on the Gregorian calendar in British order.
 */
object DateDisplay {
    private val ENGLISH_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)
    private val ENGLISH_NUMERIC = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    private val ENGLISH_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val ENGLISH_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.UK)

    fun date(date: LocalDate, language: AppLanguage): String =
        if (language == AppLanguage.ENGLISH) ENGLISH_DATE.format(date)
        else jalaliLabel(date)

    /** Compact date plus a clock time already formatted as HH:mm:ss. */
    fun dateTime(date: LocalDate, time: String, language: AppLanguage): String =
        if (language == AppLanguage.ENGLISH) "${ENGLISH_NUMERIC.format(date)} $time"
        else {
            val jalali = JalaliDate.of(date)
            String.format(Locale.US, "%04d/%02d/%02d %s", jalali.year, jalali.month, jalali.day, time)
        }

    /**
     * The Iranian year the charts already count. Persian keeps the Jalali number;
     * English shows the same year's Gregorian span, without moving any bucket.
     */
    fun jalaliYearRange(year: Int, language: AppLanguage): String {
        if (language != AppLanguage.ENGLISH) return year.toString()
        val start = JalaliDate(year, 1, 1).toGregorian()
        val endMonth = JalaliDate(year, 12, 1)
        val end = JalaliDate(year, 12, endMonth.lastDay()).toGregorian()
        return "${ENGLISH_DAY.format(start)} ${start.year} – ${ENGLISH_DAY.format(end)} ${end.year}"
    }

    /**
     * Chart label under a year-view column. Persian keeps the Jalali month name.
     * English uses the Gregorian months of that same bucket, short enough to stand in the slot.
     */
    fun jalaliMonthChart(year: Int, month: Int, language: AppLanguage): String {
        if (language != AppLanguage.ENGLISH) return JalaliDate.MONTHS[month - 1]
        val (start, end) = jalaliMonthBounds(year, month)
        val startMonth = ENGLISH_MONTH.format(start)
        val endMonth = ENGLISH_MONTH.format(end)
        return if (startMonth == endMonth) startMonth else "$startMonth–$endMonth"
    }

    /** Full name of the same Iranian month bucket, for the screen reader. */
    fun jalaliMonthName(year: Int, month: Int, language: AppLanguage): String {
        if (language != AppLanguage.ENGLISH) return JalaliDate.MONTHS[month - 1]
        val (start, end) = jalaliMonthBounds(year, month)
        return "${ENGLISH_DAY.format(start)}–${ENGLISH_DAY.format(end)}"
    }

    private fun jalaliMonthBounds(year: Int, month: Int): Pair<LocalDate, LocalDate> {
        val start = JalaliDate(year, month, 1)
        return start.toGregorian() to JalaliDate(year, month, start.lastDay()).toGregorian()
    }

    private fun jalaliLabel(date: LocalDate): String {
        val jalali = JalaliDate.of(date)
        return "${jalali.day} ${JalaliDate.MONTHS[jalali.month - 1]} ${jalali.year}"
    }
}
