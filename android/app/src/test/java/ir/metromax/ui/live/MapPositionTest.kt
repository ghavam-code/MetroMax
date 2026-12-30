package ir.metromax.ui.live

import ir.metromax.model.GpsFix
import org.junit.Assert.*
import org.junit.Test

class MapPositionTest {
    private val now = 100_000L
    private val gps = GpsFix(now, 35.7, 51.3, 10f)
    private val network = gps.copy(lon = 51.36, accuracyM = 60f)

    @Test fun grossMismatchUsesFlaggedEstimateOnly() {
        assertEquals(MapPosition(network, true, true), MapPosition.choose(gps, network, now))
        assertEquals(gps, MapPosition.choose(gps, network.copy(lon = 51.301), now).fix)
        assertEquals(gps, MapPosition.choose(gps, network.copy(accuracyM = 900f), now).fix)
    }

    @Test fun ageAndMovementMatter() {
        assertEquals(gps, MapPosition.choose(gps, network.copy(timeMillis = now - 20_000, lon = 51.31), now).fix)
        assertEquals(gps, MapPosition.choose(gps, null, now + 15_000).fix)
        assertEquals(MapPosition(network, true, false), MapPosition.choose(gps, network, now + 15_001))
        assertNull(MapPosition.choose(gps, network, now + 30_001).fix)
        assertNull(MapPosition.choose(gps, network, now - 1).fix)
    }
}
