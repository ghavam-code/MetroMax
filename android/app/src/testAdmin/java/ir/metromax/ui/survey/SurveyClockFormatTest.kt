package ir.metromax.ui.survey

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the clock's display independently of Compose and the phone's local time zone. */
class SurveyClockFormatTest {
    @Test
    fun showsJalaliDateAndPersianDigitsDownToTheSecond() {
        val millis = Instant.parse("2026-11-27T06:15:08Z").toEpochMilli()

        assertEquals("۱۴۰۵/۰۹/۰۶ ۰۹:۴۵:۰۸", SurveyClockFormat.at(millis))
    }

    @Test
    fun changesTheDateAtMidnightInTehran() {
        val before = Instant.parse("2026-11-27T20:29:59Z").toEpochMilli()
        val midnight = Instant.parse("2026-11-27T20:30:00Z").toEpochMilli()

        assertEquals("۱۴۰۵/۰۹/۰۶ ۲۳:۵۹:۵۹", SurveyClockFormat.at(before))
        assertEquals("۱۴۰۵/۰۹/۰۷ ۰۰:۰۰:۰۰", SurveyClockFormat.at(midnight))
    }
}
