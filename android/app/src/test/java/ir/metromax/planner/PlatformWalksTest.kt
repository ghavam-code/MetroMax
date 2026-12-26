package ir.metromax.planner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class PlatformWalksTest {
    @Before
    fun loadApprovedTable() {
        val repo = File(System.getProperty("metromax.repo") ?: "../..")
        val file = File(repo, "android/app/src/main/assets/database/brt_transfers.csv")
        PlatformWalks.install(file.readText())
    }

    @Test
    fun onlyReviewedCrossingIsBidirectional() {
        for (platform in listOf(105429, 105427)) {
            assertTrue(PlatformWalks.approved(142, platform))
            assertTrue(PlatformWalks.approved(platform, 142))
            assertFalse(PlatformWalks.approved(143, platform))
        }
        assertFalse(PlatformWalks.approved(105429, 105427))
        assertFalse(PlatformWalks.approved(142, 105423))
        assertTrue(PlatformWalks.walkM(142, 105429)!! in 1..450)
    }
}
