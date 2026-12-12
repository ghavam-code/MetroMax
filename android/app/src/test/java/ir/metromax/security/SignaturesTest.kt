package ir.metromax.security

import ir.metromax.BuildConfig
import ir.metromax.online.Entitlement
import ir.metromax.online.ReferenceUpdates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignaturesTest {
    private val usesProductionKey = BuildConfig.BUILD_TYPE != "dev"
    @Test
    fun the_standard_ed25519_test_vector_checks_out() {
        // RFC 8032, 7.1, test 1 (empty message).
        val pub = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val sig =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        assertTrue(Signatures.verify("", sig, pub))
        assertFalse(Signatures.verify("x", sig, pub))
        assertFalse(Signatures.verify("", "zz", pub))
    }

    /** Made with the owner's key (tools/publish/signing.py): the app's public key must accept it. */
    private val entitlementSig =
        "e3d0e0587b368a4e205ba83ee4b95031334626ae49715e733129dfc699d1e4651977538a6be9bb8836215adbc2a809c474f7763d509433d6a7633fb847d82408"

    @Test
    fun a_signed_subscription_proves_pro_only_for_its_user_in_time_and_unchanged() {
        val e = Entitlement(17, 1_800_000_000_000, 1_764_800_000_000, entitlementSig)
        val now = 1_764_900_000_000
        assertEquals(if (usesProductionKey) 1_800_000_000_000L else null, e.proUntil(17, now))
        assertNull(e.proUntil(18, now))
        assertNull(e.copy(proUntilMs = 1_900_000_000_000).proUntil(17, now))
        // The clock set back before the server's time, or a copy kept past the recheck, proves nothing.
        assertNull(e.proUntil(17, 1_764_000_000_000))
        assertNull(e.proUntil(17, 1_764_800_000_000 + Entitlement.RECHECK_MS + 1))
    }

    @Test
    fun the_servers_signed_end_is_taken_as_it_is_for_its_user_only() {
        val e = Entitlement(17, 1_800_000_000_000, 1_764_800_000_000, entitlementSig)
        assertEquals(
            if (usesProductionKey) 1_800_000_000_000L else null,
            e.verifiedUntil(17, 1_764_900_000_000)
        )
        assertNull(e.verifiedUntil(18, 1_764_900_000_000))
        assertNull(e.copy(proUntilMs = 1).verifiedUntil(17, 1_764_900_000_000))
    }

    @Test
    fun a_bundle_signature_from_the_owners_tool_checks_out() {
        val sig =
            "edaa47ea369c02b2394ab4950815eb3aa970545503a96bebf051385b438c9f9db00891873e2dd494ab1aa81a4b536499ba2db66b533399b0738cda863d2b000e"
        assertEquals(
            usesProductionKey,
            Signatures.verify(ReferenceUpdates.message("network", 1795903141, "abc", 0), sig)
        )
        assertFalse(
            Signatures.verify(
                ReferenceUpdates.message("network", 1795903142, "abc", 0),
                sig
            )
        )
    }

    @Test
    fun an_answer_that_is_not_ok_is_no_entitlement() {
        assertNull(Entitlement.parse("""{"ok":false,"reason":"no_key"}"""))
        assertEquals(
            17L,
            Entitlement.parse("""{"ok":true,"user_id":17,"pro_until_ms":0,"server_time_ms":5,"signature":"ab"}""")?.userId
        )
    }
}
