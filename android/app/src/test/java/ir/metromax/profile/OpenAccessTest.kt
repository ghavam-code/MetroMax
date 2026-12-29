package ir.metromax.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server's free period (base_setting pro_for_all): Pro features for everyone, but not a subscription. */
class OpenAccessTest {
    private val now = 1_000_000L

    @Test fun onlyCompleteMatchingPairsCanGrantVerification() {
        val number = "09120000000"
        val id = "1234567891"
        val local = Profile().reconcileIdentity(1, number, id)
        assertTrue(local.verified)
        assertTrue(local.reconcileIdentity(1, "+989120000000", id).verified)
        assertFalse(local.reconcileIdentity(1, "09120000001", id).verified)
        assertFalse(local.reconcileIdentity(1, number, "9876543210").verified)
        assertFalse(local.reconcileIdentity(0, number, id).verified)
        assertTrue(local.reconcileIdentity(1, "", "").verified)
        assertFalse(Profile().reconcileIdentity(1, number, "**34567891").verified)
        assertFalse(Profile().reconcileIdentity(1, "0912****000", id).verified)
        assertFalse(Profile(mobile = "09120000001").reconcileIdentity(1, number, id).verified)
    }

    @Test fun restoredIdentityRetainsServerVerificationWhileManualEditsInvalidateIt() {
        val empty = Profile().withServerKyc(1)
        val filled = empty.copy(mobile = "09120000000", nationalId = "1234567891")
        assertTrue(empty.reconcileIdentity(1, filled.mobile, filled.nationalId).verified)
        assertFalse(filled.reconcileIdentity(0, filled.mobile, filled.nationalId).verified)
        assertFalse(filled.checkedIdentity(empty).verified)
        assertFalse(filled.copy(nationalId = "changed").checkedIdentity(filled).verified)
        assertFalse(filled.copy(mobile = "changed").checkedIdentity(filled).mobileVerified)
    }

    @Test
    fun theFreePeriodOpensTheProFeatures() {
        val p = Profile(openAccess = true)
        assertTrue(p.access(now).pro)
        assertTrue(AccessPolicy.allows(p.access(now), Feature.VERIFY_IDENTITY))
        // A promotional badge must not qualify as a subscription renewal.
        assertFalse(p.isPro(now))
    }

    @Test
    fun promotionOnlyBypassesSubscription() {
        val key = ir.metromax.online.BaseSettings.PRO_FOR_ALL
        for (enabled in listOf(0L, 1L)) {
            val settings = ir.metromax.online.BaseSettings(mapOf(key to enabled))
            val profile = Profile(
                openAccess = settings.proForAll,
                rules = mapOf(Feature.GAMES_PLAY to Need.PRO_KYC1)
            )
            assertFalse(profile.can(Feature.GAMES_PLAY))
            val verified = profile.withServerKyc(1)
            org.junit.Assert.assertEquals(enabled == 1L, verified.can(Feature.GAMES_PLAY))
            assertFalse(
                verified.copy(rules = mapOf(Feature.GAMES_PLAY to null)).can(Feature.GAMES_PLAY)
            )
        }
    }

    @Test
    fun withoutItNothingOpens() {
        assertFalse(Profile().access(now).pro)
    }

    @Test
    fun paidProDoesNotNeedVerification() {
        val paid = Profile(proUntil = now + 86_400_000L, openAccess = false)
        assertFalse(paid.verified)
        assertTrue(paid.isPro(now))
        assertTrue(paid.access(now).pro)
    }

    @Test
    fun freePeriodDoesNotNeedVerification() {
        val open = Profile(openAccess = true)
        assertFalse(open.verified)
        assertTrue(open.access(now).pro)
        assertFalse(open.isPro(now))
        assertFalse(open.copy(openAccess = false).access(now).pro)
        val paid = open.withServerKyc(1).copy(proUntil = now + 1)
        assertTrue(paid.copy(openAccess = false).access(now).pro)
        assertFalse(paid.copy(openAccess = false).access(now + 1).pro)
    }

    @Test
    fun stepOneFollowsTheServerBothWays() {
        val verified = Profile().withServerKyc(1)
        assertTrue(verified.verified)
        assertFalse(verified.withServerKyc(0).verified)
        // The documents of steps 2 and 3 live on the phone: never taken away by the server's count.
        assertTrue(Profile(idCardSubmitted = true).withServerKyc(0).idCardSubmitted)
    }
}
