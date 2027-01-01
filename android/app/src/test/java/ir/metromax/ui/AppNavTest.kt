package ir.metromax.ui

import org.junit.Assert.*
import org.junit.Test

class AppNavTest {
    @Test fun drawerSelectionsDiscardUnrelatedVisits() {
        val nav = AppNav("map")
        nav.chooseMenu("trip")
        nav.chooseMenu("profile")
        nav.go("edit")
        assertTrue(nav.back())
        assertEquals("profile", nav.current)
        assertFalse(nav.back())
        assertTrue(nav.atMenuRoot)
    }

    @Test fun popVisitsWithoutAddingAnInverseVisit() {
        val nav = AppNav("map").apply { home = "map" }
        listOf("station", "shop", "wallet", "wallet").forEach(nav::go)
        for (page in listOf("shop", "station", "map")) {
            assertTrue(nav.back())
            assertEquals(page, nav.current)
        }
        assertFalse(nav.back())
    }

    @Test fun choosingHomeFromMenuEndsTheTrail() {
        val nav = AppNav("map").apply { home = "map" }
        nav.chooseMenu("trip")
        nav.chooseMenu("map")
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
