package ir.metroyab.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    @Test
    fun inviteCodesAreStableAndValid() {
        val c = Invites.codeFor("c36805bd1234")
        assertEquals(c, Invites.codeFor("c36805bd1234"))
        assertTrue(Invites.isCode(c))
        assertTrue(c != Invites.codeFor("aa11"))
    }

    @Test
    fun nationalIdCheckDigit() {
        listOf("0013542419", "0079123457", "1273654323", "۰۰۱۳۵۴۲۴۱۹").forEach { assertTrue(it, Validators.nationalId(it)) }
        listOf("0013542418", "1111111111", "12345", "abcdefghij", "").forEach { assertFalse(it, Validators.nationalId(it)) }
    }

    @Test
    fun mobileNumbersAreNormalised() {
        assertEquals("09121234567", Validators.normalizeMobile("09121234567"))
        assertEquals("09121234567", Validators.normalizeMobile("+98 912 123 4567"))
        assertEquals("09121234567", Validators.normalizeMobile("۰۹۱۲۱۲۳۴۵۶۷"))
        assertEquals("09121234567", Validators.normalizeMobile("9121234567"))
        assertNull(Validators.normalizeMobile("0212345678"))
    }

    @Test
    fun hundredRanksInRisingOrder() {
        assertEquals(100, Ranks.all.size)
        assertEquals(0, Ranks.all.first().minPoints)
        assertTrue(Ranks.all.zipWithNext().all { (a, b) -> b.minPoints > a.minPoints })
        assertEquals(1, Ranks.progress(0).rank.level)
        assertEquals(100, Ranks.progress(Int.MAX_VALUE).rank.level)
        assertEquals(10, Tier.entries.size)
        assertEquals(Ranks.all.size, Ranks.all.map { it.title }.toSet().size)
    }

    @Test
    fun topRankTakesFiveYearsOfDailyRoundTrips() {
        // A round trip of 30 stations in all, every day.
        fun days(n: Int) = Points.of(RideStats(trips = 2 * n, stations = 30 * n))
        assertTrue(days(5 * 365 + 1) >= Ranks.TOP)
        assertTrue(Ranks.progress(days(4 * 365)).rank.level < 100)
        assertEquals(100, Ranks.progress(days(1826)).rank.level)
    }

    @Test
    fun proAvatarsNeedPro() {
        assertTrue(Avatars.allowed(1, pro = false))
        assertTrue(Avatars.allowed(2, pro = false))
        assertFalse(Avatars.allowed(3, pro = false))
        assertEquals(100, Avatars.COUNT)
        assertTrue(Avatars.allowed(100, pro = true))
        assertFalse(Avatars.allowed(101, pro = true))
        assertEquals(100, Avatars.all.map { it.title }.toSet().size)
    }

    @Test
    fun nationalIdAcceptsPastedFormsAndPutsTheLeadingZeroBack() {
        // 0013542419 typed without its leading zeros, with spaces, dashes and Persian digits
        listOf("13542419", "013542419", "001-354-2419", "۰۰۱ ۳۵۴ ۲۴۱۹", "0013542419‌").forEach { assertTrue(it, Validators.nationalId(it)) }
        assertEquals("0013542419", Validators.normalizeNationalId("13542419"))
        listOf("1234567", "00135424190", "0013542418").forEach { assertFalse(it, Validators.nationalId(it)) }
    }
}
