package ir.metromax.profile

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
        listOf("0013542419", "0079123457", "1273654323", "۰۰۱۳۵۴۲۴۱۹").forEach {
            assertTrue(
                it,
                Validators.nationalId(it)
            )
        }
        listOf("0013542418", "1111111111", "12345", "abcdefghij", "").forEach {
            assertFalse(
                it,
                Validators.nationalId(it)
            )
        }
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
    fun topRankTakesMoreThanFiveYearsAndNoRankComesInAFewDays() {
        // A round trip of 30 stations in all, every day.
        fun days(n: Int) = Points.of(RideStats(trips = 2 * n, stations = 30 * n))
        assertTrue(Ranks.progress(days(5 * 365 + 2)).rank.level < 100)
        assertEquals(100, Ranks.progress(days(7 * 365)).rank.level)
        // Three days of riding do not lift anybody a rank, from any rank.
        assertEquals(1, Ranks.progress(days(3)).rank.level)
        assertTrue(Ranks.all.zipWithNext().all { (x, y) -> y.minPoints - x.minPoints > days(3) })
    }

    @Test
    fun aRankIsNewsOnlyWhenAboveTheLastOneTold() {
        val second = Ranks.all[1].minPoints
        assertEquals(RankStep(1, null), RankNews.step(-1, 0))                 // first look: silent
        assertEquals(null, RankNews.step(1, second - 1).gained)
        assertEquals(2, RankNews.step(1, second).gained?.level)
        assertEquals(null, RankNews.step(2, second).gained)                   // told once
        assertEquals(
            RankStep(2, null),
            RankNews.step(40, second)
        )            // the ladder got steeper: silent
    }

    @Test
    fun onlyANewerVersionOverHttpsWithAChecksumIsOffered() {
        val sha = "a".repeat(64)
        val info =
            ir.metromax.update.UpdateInfo.parse("""{"version_code":20,"version_name":"1.2.0","url":"https://x.ir/a.apk","sha256":"$sha","extra":1}""")!!
        assertTrue(info.usableOver(19))
        assertTrue(!info.usableOver(20))                                       // never a downgrade or the same
        assertTrue(!info.copy(url = "http://x.ir/a.apk").usableOver(19))
        assertTrue(!info.copy(sha256 = "abc").usableOver(19))
        assertEquals(null, ir.metromax.update.UpdateInfo.parse("not json"))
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
        listOf(
            "13542419",
            "013542419",
            "001-354-2419",
            "۰۰۱ ۳۵۴ ۲۴۱۹",
            "0013542419‌"
        ).forEach { assertTrue(it, Validators.nationalId(it)) }
        assertEquals("0013542419", Validators.normalizeNationalId("13542419"))
        listOf("1234567", "00135424190", "0013542418").forEach {
            assertFalse(
                it,
                Validators.nationalId(it)
            )
        }
    }
}
