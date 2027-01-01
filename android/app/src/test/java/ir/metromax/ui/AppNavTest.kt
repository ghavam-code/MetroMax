package ir.metromax.ui

import org.junit.Assert.*
import org.junit.Test

class AppNavTest {
    @Test fun popVisitsWithoutAddingAnInverseVisit() {
        val nav = AppNav("map").apply { home = "map" }
        listOf("station", "shop", "wallet", "wallet").forEach(nav::go)
        for (page in listOf("shop", "station", "map")) {
            assertTrue(nav.back())
            assertEquals(page, nav.current)
        }
        assertFalse(nav.back())
    }

    @Test fun explicitHomeResetsHistory() {
        val nav = AppNav("map")
        nav.go("profile")
        nav.goHome()
        assertEquals(nav.home, nav.current)
        assertFalse(nav.back())
    }
}
