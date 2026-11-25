package ir.metromax.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessLevelTest {
    private fun level(pro: Boolean = true, verified: Boolean = false, idCard: Boolean = false, license: Boolean = false) =
        AccessLevel.of(pro, verified, idCard, license)

    @Test
    fun the_ladder_goes_up_one_step_at_a_time() {
        assertEquals(AccessLevel.NORMAL, level(pro = false))
        assertEquals(AccessLevel.PRO, level())
        assertEquals(AccessLevel.PRO_KYC1, level(verified = true))
        assertEquals(AccessLevel.PRO_KYC2, level(verified = true, idCard = true))
        assertEquals(AccessLevel.PRO_KYC3, level(verified = true, idCard = true, license = true))
    }

    @Test
    fun documents_without_the_earlier_steps_count_for_nothing() {
        // A licence alone, or a card without the Shahkar match, does not skip a step.
        assertEquals(AccessLevel.PRO, level(idCard = true, license = true))
        assertEquals(AccessLevel.PRO_KYC1, level(verified = true, license = true))
        // Without Pro the role stays at the bottom, whatever else is done.
        assertEquals(AccessLevel.NORMAL, level(pro = false, verified = true, idCard = true, license = true))
    }

    @Test
    fun every_feature_is_open_from_its_minimum_up() {
        for (feature in Feature.entries) {
            for (l in AccessLevel.entries) assertEquals(l.ordinal >= feature.min.ordinal, AccessPolicy.allows(l, feature))
        }
    }

    @Test
    fun the_sellers_ladder_matches_the_rules() {
        assertTrue(AccessPolicy.allows(AccessLevel.PRO_KYC2, Feature.REGISTER_VENDOR))
        assertFalse(AccessPolicy.allows(AccessLevel.PRO_KYC2, Feature.REGISTER_SHOP))
        assertTrue(AccessPolicy.allows(AccessLevel.PRO_KYC3, Feature.REGISTER_SHOP))
        assertTrue(AccessPolicy.allows(AccessLevel.PRO_KYC3, Feature.REGISTER_VENDOR))
        assertFalse(AccessPolicy.allows(AccessLevel.PRO, Feature.WALLET))
        assertTrue(AccessPolicy.allows(AccessLevel.PRO_KYC1, Feature.WALLET))
    }

    @Test
    fun a_profile_gets_its_role_from_its_facts() {
        val p = Profile(mobileVerified = true, identityVerified = true, proUntil = Long.MAX_VALUE, idCardSubmitted = true)
        assertEquals(AccessLevel.PRO_KYC2, p.accessLevel())
        assertTrue(p.can(Feature.REGISTER_VENDOR))
        assertFalse(p.can(Feature.REGISTER_SHOP))
    }
}
