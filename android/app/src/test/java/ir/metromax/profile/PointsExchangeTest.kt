package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PointsExchangeTest {
    private val now = 1_800_000_000_000L
    private val day = PointsExchange.DAY_MS

    @Test fun a_thousand_points_buy_one_day_from_now_when_not_pro() {
        val after = PointsExchange.exchangeDay(Profile(), earned = 1_250, now = now)!!
        assertEquals(now + day, after.proUntil)
        assertEquals(1_000, after.pointsSpent)
        assertEquals(250, PointsExchange.balance(1_250, after.pointsSpent))
    }

    @Test fun a_running_pro_is_extended_from_its_end() {
        val pro = Profile(proUntil = now + 5 * day)
        assertEquals(now + 6 * day, PointsExchange.exchangeDay(pro, earned = 3_000, now = now)!!.proUntil)
    }

    @Test fun spent_points_cannot_be_spent_again_and_a_short_balance_buys_nothing() {
        assertNull(PointsExchange.exchangeDay(Profile(pointsSpent = 1_000), earned = 1_999, now = now))
        assertNull(PointsExchange.exchangeDay(Profile(), earned = 999, now = now))
        assertEquals(2, PointsExchange.daysAffordable(earned = 3_500, spent = 1_000))
        assertEquals(0, PointsExchange.balance(earned = 500, spent = 1_000))
    }

    @Test fun an_invite_gives_seven_days_of_pro() {
        val after = PointsExchange.withProDays(Profile(), InviteRewards.GIFT_DAYS, now)
        assertEquals(now + 7 * day, after.proUntil)
    }
}
