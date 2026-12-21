package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteRedeemTest {
    @Test
    fun ok_answer_is_success() {
        assertEquals(AccountResult.Ok, InviteRedeem.result("""{"ok":true,"days":7,"points":500}"""))
    }

    @Test
    fun server_reasons_are_kept() {
        val failed = InviteRedeem.result("""{"ok":false,"reason":"same_phone"}""") as AccountResult.Failed
        assertEquals("same_phone", failed.reason)
    }

    @Test
    fun broken_json_is_server_failure() {
        val failed = InviteRedeem.result("not-json") as AccountResult.Failed
        assertEquals("server", failed.reason)
        assertTrue(InviteRedeem.result("""{"ok":false}""") is AccountResult.Failed)
    }
}
