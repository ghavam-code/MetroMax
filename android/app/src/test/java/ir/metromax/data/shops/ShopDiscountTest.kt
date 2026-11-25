package ir.metromax.data.shops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopDiscountTest {
    @Test
    fun only_none_five_and_ten_percent_are_valid() {
        assertEquals(listOf(0, 5, 10), ShopDiscount.OPTIONS)
        listOf(0, 5, 10).forEach { assertTrue(ShopDiscount.valid(it)) }
        listOf(-5, 1, 7, 15, 50, 100).forEach { assertFalse(ShopDiscount.valid(it)) }
    }

    @Test
    fun the_discounted_price_is_rounded_in_the_sellers_favour() {
        assertEquals(95_000L, ShopDiscount.discounted(100_000, 5))
        assertEquals(90_000L, ShopDiscount.discounted(100_000, 10))
        assertEquals(100_000L, ShopDiscount.discounted(100_000, 0))
        // 10 % of 1,999 is 199.9: the customer gets 199 off, not 200.
        assertEquals(1_800L, ShopDiscount.discounted(1_999, 10))
        // An invalid percent is ignored rather than trusted.
        assertEquals(100_000L, ShopDiscount.discounted(100_000, 90))
    }
}
