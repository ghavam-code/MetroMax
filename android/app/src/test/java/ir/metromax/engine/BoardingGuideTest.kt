package ir.metromax.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Direction comes from the planned remaining stops and a unique matching service, never a guessed terminal. */
class BoardingGuideTest {
    @Test fun aemmeBoardsBrtThreeTowardKhavaran() {
        val network = ReplayTest().loadReferenceForTmp().network
        val tracker = TripTracker(network, listOf(5064, 5063, 5062))
        tracker.start(Trip(5062, originId = 5064), 5064)
        val route = tracker.progress()?.boardingRoute(network)
        assertEquals(5054, route?.stopIds?.lastOrNull())
        assertEquals("پایانه خاوران", network.stationById[route!!.stopIds.last()]?.nameFa)
    }

    @Test fun mahallatiBoardsTheOppositeBrtThreeTerminal() {
        val network = ReplayTest().loadReferenceForTmp().network
        val tracker = TripTracker(network, listOf(5062, 5063, 5064))
        tracker.start(Trip(5064, originId = 5062), 5062)
        val terminal = tracker.progress()?.boardingRoute(network)?.stopIds?.lastOrNull()
        assertEquals("پایانه علم و صنعت جنوبی", network.stationById[terminal]?.nameFa)
    }

    @Test fun basijBoardsMetroSevenTowardKetab() {
        val network = ReplayTest().loadReferenceForTmp().network
        val tracker = TripTracker(network, listOf(142, 141, 140, 139, 138, 137, 68, 94, 95, 96, 97, 98, 99, 100, 101))
        tracker.start(Trip(101, originId = 142), 142)
        val terminal = tracker.progress()?.boardingRoute(network)?.stopIds?.lastOrNull()
        assertEquals(127, terminal)
        assertEquals("میدان کتاب", network.stationById[terminal]?.nameFa)
    }

    @Test fun aSharedPrefixWithoutAUniqueTerminalIsNotGuessed() {
        val network = ReplayTest().loadReferenceForTmp().network
        val remaining = listOf(ir.metromax.model.PlannedStop(5063, "brt-3", false))
        val matches = network.routes.filter { route ->
            route.lineId == "brt-3" && route.stopIds.indexOf(5064) >= 0 &&
                route.stopIds.drop(route.stopIds.indexOf(5064) + 1).take(1) == listOf(5063)
        }.distinctBy { it.stopIds.lastOrNull() }
        if (matches.size != 1) {
            assertNull(network.serviceFor(5064, "brt-3", remaining))
        } else {
            assertEquals(matches.single().stopIds.lastOrNull(), network.serviceFor(5064, "brt-3", remaining)?.stopIds?.lastOrNull())
        }
    }
}
