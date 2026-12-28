package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenRetainTest {
    @Test fun sessionRejectionRequiresTheDatabaseError() {
        val ended = """{"code":"P0001","message":"session_ended"}"""
        assertEquals(true, ServerApi.isSessionRejection(400, ended))
        assertEquals(false, ServerApi.isSessionRejection(503, ended))
        assertEquals(false, ServerApi.isSessionRejection(401, "session_ended"))
        assertEquals(false, ServerApi.isSessionRejection(403, ended.replace("P0001", "denied")))
        assertEquals(false, ServerApi.isSessionRejection(401, ended.replace("session_ended", "not_session_ended")))
    }

    @Test fun onlyLoginStartsCanRequestReplacement() {
        for (action in LoginAction.entries) {
            assertEquals(action == LoginAction.PASSWORD || action == LoginAction.SEND,
                LoginRequest(action).canRecoverToken())
        }
        assertEquals(false, LoginRequest(LoginAction.SEND, purpose = "change").canRecoverToken())
    }

    @Test
    fun temporaryKeystoreFailureWaitsAndDoesNotRegister() {
        assertEquals(TokenRetain.Next.WAIT, TokenRetain.next(TokenRetain.Read.TEMPORARY, recover = false))
        assertEquals(TokenRetain.Next.WAIT, TokenRetain.next(TokenRetain.Read.TEMPORARY, recover = true))
    }

    @Test
    fun unreadableTokenStaysUntilThePersonLogsIn() {
        assertEquals(TokenRetain.Next.HOLD, TokenRetain.next(TokenRetain.Read.LOST, recover = false))
        assertEquals(TokenRetain.Next.REGISTER, TokenRetain.next(TokenRetain.Read.LOST, recover = true))
    }

    @Test
    fun missingTokenRegistersAndReadyTokenIsUsed() {
        assertEquals(TokenRetain.Next.REGISTER, TokenRetain.next(TokenRetain.Read.ABSENT, recover = false))
        assertEquals(TokenRetain.Next.USE, TokenRetain.next(TokenRetain.Read.READY, recover = false))
    }
}
