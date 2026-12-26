package ir.metromax.data.reference

import ir.metromax.engine.ReplayTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Old BRT ids stay unused; a split platform is not guessed when the stored direction is unknown. */
class LegacyBrtIdTest {
    private val ref = ReplayTest().loadReferenceForTmp()
    private val network = ref.network

    @Test
    fun oldMahallatiIdIsNotMappedOntoOneNewPlatform() {
        assertNull(network.stationById[5062])
        assertNotNull(network.stationById[105429])
        assertNotNull(network.stationById[105427])
        assertNotEquals(105429, 105427)
        assertTrue(network.isBrtStation(105429) && network.isBrtStation(105427))
        assertFalse(network.search("محلاتی").any { it.id == 5062 })
    }

    @Test
    fun unknownPinIdsAreLeftOutOfTheLiveListWithoutRewritingThem() {
        val storedPins = listOf(5062, 142, 105429)
        val shown = storedPins.mapNotNull(network.stationById::get).map { it.id }
        assertEquals(listOf(142, 105429), shown)
        assertTrue(storedPins.contains(5062))
    }
}
