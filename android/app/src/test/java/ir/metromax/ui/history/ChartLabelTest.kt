package ir.metromax.ui.history

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartLabelTest {
    @Test
    fun englishWeekdaysShortenAndPersianStays() {
        assertEquals("Wed", shortChartLabel("Wednesday"))
        assertEquals("چهارشنبه", shortChartLabel("چهارشنبه"))
    }
}
