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

    private fun jalaliLabel(date: LocalDate): String {
        val jalali = JalaliDate.of(date)
        return "${jalali.day} ${JalaliDate.MONTHS[jalali.month - 1]} ${jalali.year}"
    }
}
