package ir.metromax.ui.survey

import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.schedule.DateDisplay
import ir.metromax.schedule.TehranClock
import ir.metromax.util.format.persianDigits
import ir.metromax.util.format.uiDigits
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats survey timestamps in the same Tehran time zone used when reviewing a recording. */
internal object SurveyClockFormat {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    /** Tehran time; Persian keeps the Jalali day and digits, English uses the Gregorian day. */
    fun at(epochMillis: Long): String {
        val time = TehranClock.at(epochMillis)
        val text = DateDisplay.dateTime(time.toLocalDate(), timeFormat.format(time), AppLocale.current)
        return if (AppLocale.current == AppLanguage.PERSIAN) persianDigits(text) else uiDigits(text)
    }
}
