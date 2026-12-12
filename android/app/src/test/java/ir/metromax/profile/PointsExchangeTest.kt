package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class PointsExchangeTest {
    private val now = 1_800_000_000_000L
    private val day = PointsExchange.DAY_MS

    @Test
    fun an_invite_gives_seven_days_of_pro() {
        val after = PointsExchange.withProDays(Profile(), InviteRewards.GIFT_DAYS, now)
        assertEquals(now + 7 * day, after.proUntil)
    }
}
