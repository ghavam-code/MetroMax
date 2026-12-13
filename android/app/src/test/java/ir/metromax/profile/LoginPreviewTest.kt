package ir.metromax.profile

import org.junit.Assert.*
import org.junit.Test

class LoginPreviewTest {
    @Test fun oneGiftPerIdentityAndNoAutomaticReassignment() {
        val login = LoginPreview()
        fun enter(id: String, mobile: String) = login.confirm(requireNotNull(login.request(id, mobile)))
        assertNull(login.request("123", "09121111111"))
        val code = requireNotNull(login.request("0013542419", "09121111111"))
        assertEquals(LoginPreview.Result.WRONG, login.confirm(""))
        assertEquals(LoginPreview.Result.NEW, login.confirm(code))
        assertEquals(LoginPreview.Result.WRONG, login.confirm(code))
        assertEquals(LoginPreview.Result.RETURNING, enter("۰۰۱۳۵۴۲۴۱۹", "+989121111111"))
        assertEquals(LoginPreview.Result.CONFLICT, enter("0013542419", "09120000000"))
        assertEquals(LoginPreview.Result.CONFLICT, enter("0084575948", "09121111111"))
        assertEquals(LoginPreview.Result.NEW, enter("0084575948", "09120000000"))
    }
}
