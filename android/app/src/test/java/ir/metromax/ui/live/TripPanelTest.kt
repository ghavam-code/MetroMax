package ir.metromax.ui.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only content that can actually be drawn should expose the bottom sheet. */
class TripPanelTest {
    @Test
    fun noContentHidesButton() {
        assertFalse(hasTripPanel(false, false, false, false, false))
    }

    @Test
    fun eachLiveCardCanOpenThePanel() {
        assertTrue(hasTripPanel(false, false, true, false, false))
        assertTrue(hasTripPanel(false, false, false, true, false))
        assertTrue(hasTripPanel(false, false, false, false, true))
    }

    @Test
    fun offlineRequiresItsOwnRoute() {
        assertFalse(hasTripPanel(true, false, true, true, true))
        assertTrue(hasTripPanel(true, true, false, false, false))
    }
}
