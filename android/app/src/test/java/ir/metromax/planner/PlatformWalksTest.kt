package ir.metromax.planner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformWalksTest {
    @Test fun onlyReviewedCrossingIsBidirectional() {
        for (platform in listOf(105429, 105427)) {
            assertTrue(PlatformWalks.approved(142, platform))
            assertTrue(PlatformWalks.approved(platform, 142))
            assertFalse(PlatformWalks.approved(143, platform))
        }
        assertFalse(PlatformWalks.approved(105429, 105427))
        assertFalse(PlatformWalks.approved(142, 105423))
    }
}
