package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsSnapshotTest {
    @Test
    fun activePricesAndAccessAreReadTogether() {
        val parsed = requireNotNull(
            BaseSettings.decoded(
                """
            {"settings":[],"sections":[{"section_key":"ChatGame","is_active":false,"subscription":"free","account":"NotVerify"}],
             "plans":[{"plan_id":"one","duration_months":1,"price_toman":50000,"purchase_discount_percent":5,
                      "renewal_discount_percent":10,"is_active":true},{"plan_id":"six","is_active":false,"price_toman":null}]}
        """.trimIndent()
            )
        )
        assertFalse(parsed.chatEnabled)
        val plan = parsed.subscriptionPlans.single()
        assertEquals(47500L, plan.price(false))
        assertEquals(45000L, plan.price(true))
        assertNull(BaseSettings.decoded("""{"settings":[],"sections":[]}"""))
    }
}
