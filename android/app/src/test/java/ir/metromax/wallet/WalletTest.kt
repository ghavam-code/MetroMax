package ir.metromax.wallet

import ir.metromax.profile.ProPlans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletTest {
    @Test
    fun userCodesCatchEveryOneDigitTypo() {
        val code = UserCode.forDevice("c36805bd0123456789")
        assertEquals(UserCode.LENGTH, code.length)
        assertTrue(UserCode.isValid(code))
        assertEquals(code, UserCode.forDevice("c36805bd0123456789"))
        // Any single wrong digit is rejected: money never goes to a neighbour's code.
        for (i in code.indices) for (d in '0'..'9') {
            if (d == code[i]) continue
            val typo = code.substring(0, i) + d + code.substring(i + 1)
            assertFalse(typo, UserCode.isValid(typo))
        }
        assertTrue(UserCode.isValid(UserCode.pretty(code)))
    }

    @Test
    fun operatorFromPrefix() {
        assertEquals(Operator.MCI, Operators.of("09121234567"))
        assertEquals(Operator.IRANCELL, Operators.of("09351234567"))
        assertEquals(Operator.RIGHTEL, Operators.of("+989211234567"))
        assertNull(Operators.of("02112345678"))
    }

    @Test
    fun renewalIsDiscountedAndAddedAfterTheCurrentEnd() {
        val plan = ProPlans.all.first()
        assertEquals(plan.priceToman * 9 / 10, plan.price(renewal = true))
        val now = 1_000_000_000_000L
        val end = now + 10L * 24 * 3600 * 1000
        assertEquals(end + 30L * 24 * 3600 * 1000, ProPlans.extend(end, 1, now))
        assertEquals(now + 30L * 24 * 3600 * 1000, ProPlans.extend(0, 1, now))
    }
}
