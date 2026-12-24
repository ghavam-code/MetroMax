package ir.metromax.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class MapPlaceTest {
    @Test
    fun englishFallsBackToPersianWhenTheLatinLabelIsMissing() {
        val place = MapPlace(2, 10f, 20f, "تجریش", "")
        assertEquals("تجریش", place.shown(true))
        assertEquals("تجریش", place.shown(false))
    }

    @Test
    fun englishUsesTheLatinLabelWhenPresent() {
        val place = MapPlace(2, 10f, 20f, "تجریش", "Tajrish")
        assertEquals("Tajrish", place.shown(true))
        assertEquals("تجریش", place.shown(false))
    }
}
