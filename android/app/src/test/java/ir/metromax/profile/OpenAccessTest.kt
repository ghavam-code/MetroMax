package ir.metromax.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server's free period (base_setting pro_for_all): Pro features for everyone, but not a subscription. */
class OpenAccessTest {
    private val now = 1_000_000L

    @Test
    fun theFreePeriodOpensTheProFeatures() {
        val p = Profile(openAccess = true)
        assertTrue(p.access(now).pro)
        assertTrue(AccessPolicy.allows(p.access(now), Feature.VERIFY_IDENTITY))
        // Still no subscription: no badge, no Pro avatars (the card itself asks the server for a bought one).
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
    fun stepOneFollowsTheServerBothWays() {
        val verified = Profile().withServerKyc(1)
        assertTrue(verified.verified)
        assertFalse(verified.withServerKyc(0).verified)
        // The documents of steps 2 and 3 live on the phone: never taken away by the server's count.
        assertTrue(Profile(idCardSubmitted = true).withServerKyc(0).idCardSubmitted)
    }
}
