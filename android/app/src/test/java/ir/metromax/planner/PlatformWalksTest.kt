package ir.metromax.planner

import org.junit.Assert.assertEquals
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
        assertTrue(PlatformWalks.walkM(142, 105429)!! in 1.0..450.0)
        assertEquals(92, PlatformWalks.walkSeconds(142, 105429, 1.25))
        assertEquals(99, PlatformWalks.walkSeconds(105427, 142, 1.25))
    }

    @Test
    fun eachDirectionIsIndependentAndInvalidRowsStayOut() {
        PlatformWalks.install(
            """
            metro_id,platform_id,line_id,direction,walk_m,walk_s,enter,exit,valid,note
            1,11,brt-1,B,100.4,80,1,1,1,both
            1,12,brt-1,R,110.6,85,1,0,1,enter only
            1,13,brt-1,B,120.2,90,0,1,1,exit only
            1,14,brt-1,R,130.0,95,0,0,1,neither
            1,15,brt-1,B,140.0,99,1,1,0,invalid
            broken,row
            """.trimIndent()
        )
        assertTrue(PlatformWalks.approved(1, 11) && PlatformWalks.approved(11, 1))
        assertTrue(PlatformWalks.approved(12, 1) && !PlatformWalks.approved(1, 12))
        assertTrue(PlatformWalks.approved(1, 13) && !PlatformWalks.approved(13, 1))
        assertFalse(PlatformWalks.approved(1, 14) || PlatformWalks.approved(14, 1))
        assertFalse(PlatformWalks.approved(1, 15) || PlatformWalks.approved(15, 1))
        assertEquals(110.6, PlatformWalks.walkM(1, 12)!!, 0.001)
    }
}
