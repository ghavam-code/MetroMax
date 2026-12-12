package ir.metromax.ui.survey

import ir.metromax.schedule.JalaliDate
import ir.metromax.schedule.TehranClock
import ir.metromax.util.format.persianDigits
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats survey timestamps in the same Tehran time zone used when reviewing a recording. */
internal object SurveyClockFormat {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    /** Uses Persian digits and the Jalali date so a rider can read the timestamp directly. */
    fun at(epochMillis: Long): String {
        val time = TehranClock.at(epochMillis)
        val date = JalaliDate.of(time.toLocalDate())
        val text = String.format(
            Locale.US,
            "%04d/%02d/%02d %s",
            date.year,
            date.month,
            date.day,
            timeFormat.format(time)
        )
        return persianDigits(text)
    }
}
