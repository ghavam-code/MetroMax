package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteCreditTest {
    private val month = ProPlans.all.first { it.months == 1 }

    @Test
    fun ten_days_are_a_third_of_the_one_month_price() {
        assertEquals(month.priceToman / 30 * 10, ProPlans.creditToman(10))
        assertEquals(0L, ProPlans.creditToman(0))
        assertEquals(0L, ProPlans.creditToman(-5))
    }

    @Test
    fun a_small_credit_lowers_the_price_and_is_used_up() {
        val (price, left) = ProPlans.applyCredit(49_000, 10)
        assertEquals(49_000 - ProPlans.creditToman(10), price)
        assertEquals(0, left)
    }

    @Test
    fun a_credit_larger_than_the_price_never_goes_below_zero_and_keeps_the_rest() {
        // 40 days are worth more than the one-month price: the purchase is free and the rest stays for next time.
        val (price, left) = ProPlans.applyCredit(49_000, 40)
        assertEquals(0L, price)
        assertTrue(left in 9..11)
    }

    @Test
    fun without_credit_nothing_changes() {
        assertEquals(129_000L to 0, ProPlans.applyCredit(129_000, 0))
    }

    @Test
    fun the_reward_is_seven_days_of_pro_and_500_points() {
        assertEquals(7, InviteRewards.GIFT_DAYS)
        assertEquals(500, InviteRewards.POINTS)
        assertTrue(InviteRewards.POINTS > 0)
    }
}
