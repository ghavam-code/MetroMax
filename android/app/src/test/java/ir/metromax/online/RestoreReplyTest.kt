package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Test

class RestoreReplyTest {
    @Test fun tokenAloneCannotFinishLogin() {
        assertEquals(LoginReply.RESTORING, restoreReply(true, false))
        assertEquals(LoginReply.OK, restoreReply(true, true))
        assertEquals(LoginReply.ENDED, restoreReply(false, true))
        assertEquals(LoginReply.ENDED, restoreReply(false, false))
    }
}
