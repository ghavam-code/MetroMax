package ir.metromax.profile

import org.junit.Assert.*
import org.junit.Test

class LoginFormTest {
    @Test fun acceptsPersianAndInternationalIdentifiers() {
        assertEquals("0013542419", LoginForm.identifier("۰۰۱۳۵۴۲۴۱۹"))
        assertEquals("09121111111", LoginForm.identifier("+98 912 111 1111"))
        assertEquals("09121111111", LoginForm.identifier("\u200e09121111111\u200f"))
        assertNull(LoginForm.identifier("0013542418"))
        assertNull(LoginForm.identifier("abc09121111111"))
    }

    @Test fun passwordIsNeverSilentlyTruncated() {
        assertFalse(LoginForm.password("x".repeat(5)))
        assertTrue(LoginForm.password("7".repeat(6)))
        assertTrue(LoginForm.password("x".repeat(18)))
        assertTrue(LoginForm.password("ش".repeat(36)))
        assertFalse(LoginForm.password("ش".repeat(37)))
    }
}
