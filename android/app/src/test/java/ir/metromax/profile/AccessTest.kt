package ir.metromax.profile

import ir.metromax.profile.Feature.ABOUT
import ir.metromax.profile.Feature.ADMIN
import ir.metromax.profile.Feature.CHAT_SEND
import ir.metromax.profile.Feature.CHAT_VIEW
import ir.metromax.profile.Feature.COMPANIONS
import ir.metromax.profile.Feature.COMPETITION
import ir.metromax.profile.Feature.FAVOURITE_TRIPS
import ir.metromax.profile.Feature.FEEDBACK
import ir.metromax.profile.Feature.GAMES_PLAY
import ir.metromax.profile.Feature.GAMES_VIEW
import ir.metromax.profile.Feature.GUIDE
import ir.metromax.profile.Feature.INBOX
import ir.metromax.profile.Feature.INVITE_FRIENDS
import ir.metromax.profile.Feature.LIVE
import ir.metromax.profile.Feature.LIVE_TRAINS
import ir.metromax.profile.Feature.LOCAL_CHAT
import ir.metromax.profile.Feature.MEDALS
import ir.metromax.profile.Feature.MISSIONS
import ir.metromax.profile.Feature.MISSION_CHAT
import ir.metromax.profile.Feature.MISSION_GAME
import ir.metromax.profile.Feature.MISSION_INVITE_SELLER
import ir.metromax.profile.Feature.MISSION_REPORT_SHOP
import ir.metromax.profile.Feature.MISSION_WALLET_PAY
import ir.metromax.profile.Feature.ONLINE_DATA
import ir.metromax.profile.Feature.PROFILE
import ir.metromax.profile.Feature.PRO_AVATARS
import ir.metromax.profile.Feature.RANKED
import ir.metromax.profile.Feature.REGISTER_SHOP
import ir.metromax.profile.Feature.REGISTER_VENDOR
import ir.metromax.profile.Feature.SETTINGS
import ir.metromax.profile.Feature.SHOPS
import ir.metromax.profile.Feature.SHOP_DISCOUNT
import ir.metromax.profile.Feature.SHOP_DISCOUNT_BADGE
import ir.metromax.profile.Feature.SURVEY
import ir.metromax.profile.Feature.TRAVEL_ANALYSIS
import ir.metromax.profile.Feature.TRIP
import ir.metromax.profile.Feature.TRIP_TRACKING
import ir.metromax.profile.Feature.VENDOR_DISCOUNT
import ir.metromax.profile.Feature.VERIFY_IDENTITY
import ir.metromax.profile.Feature.WALLET
import ir.metromax.profile.Feature.WALLET_PAY
import ir.metromax.profile.Feature.WHY_METROMAX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner's access table (Dec 2026, docs/DATABASE_DESIGN.md §4), spelled out so it cannot drift. */
class AccessTest {
    private val free = setOf(
        TRIP,
        GUIDE,
        SHOPS,
        SHOP_DISCOUNT_BADGE,
        PROFILE,
        COMPETITION,
        INBOX,
        CHAT_VIEW,
        GAMES_VIEW,
        MISSIONS,
        SURVEY,
        FEEDBACK,
        SETTINGS,
        GAMES_PLAY,
        COMPANIONS,
        ABOUT,
        MEDALS,
        WHY_METROMAX,
        ADMIN,
        ONLINE_DATA
    )
    private val proOnly = setOf(
        LIVE,
        TRIP_TRACKING,
        LIVE_TRAINS,
        FAVOURITE_TRIPS,
        TRAVEL_ANALYSIS,
        PRO_AVATARS,
        VERIFY_IDENTITY
    )
    private val kyc1 = setOf(
        WALLET,
        WALLET_PAY,
        INVITE_FRIENDS,
        RANKED,
        MISSION_WALLET_PAY,
        MISSION_INVITE_SELLER,
        MISSION_REPORT_SHOP
    )
    private val kyc2 = setOf(REGISTER_VENDOR, VENDOR_DISCOUNT)
    private val kyc3 = setOf(REGISTER_SHOP, SHOP_DISCOUNT)
    private val both = setOf(CHAT_SEND, LOCAL_CHAT, MISSION_CHAT, MISSION_GAME)

    @Test
    fun every_feature_is_in_exactly_one_group_of_the_table() {
        val groups = listOf(free, proOnly, kyc1, kyc2, kyc3, both)
        assertEquals(Feature.entries.toSet(), groups.flatten().toSet())
        assertEquals(Feature.entries.size, groups.sumOf { it.size })
    }

    @Test
    fun each_group_asks_for_what_the_owner_said() {
        free.forEach { assertEquals(it.name, Need.NONE, it.need) }
        proOnly.forEach { assertEquals(it.name, Need.PRO, it.need) }
        kyc1.forEach { assertEquals(it.name, Need.KYC1, it.need) }
        kyc2.forEach { assertEquals(it.name, Need.KYC2, it.need) }
        kyc3.forEach { assertEquals(it.name, Need.KYC3, it.need) }
        both.forEach { assertEquals(it.name, Need.PRO_KYC1, it.need) }
    }

    @Test
    fun pro_and_verification_are_independent() {
        val verifiedNoPro = Access(pro = false, kyc = 3)
        assertTrue(AccessPolicy.allows(verifiedNoPro, WALLET))
        assertTrue(AccessPolicy.allows(verifiedNoPro, REGISTER_SHOP))
        assertFalse(AccessPolicy.allows(verifiedNoPro, LIVE))
        assertFalse(AccessPolicy.allows(verifiedNoPro, CHAT_SEND))
        val proNotVerified = Access(pro = true, kyc = 0)
        assertTrue(AccessPolicy.allows(proNotVerified, LIVE))
        assertFalse(AccessPolicy.allows(proNotVerified, WALLET))
        assertFalse(AccessPolicy.allows(proNotVerified, CHAT_SEND))
        assertTrue(AccessPolicy.allows(Access(true, 1), CHAT_SEND))
        assertFalse(AccessPolicy.allows(Access(true, 1), REGISTER_VENDOR))
    }

    @Test
    fun the_level_comes_from_the_documents_in_order() {
        assertEquals(
            Access(true, 0),
            Access.of(pro = true, verified = false, idCard = true, license = true)
        )
        assertEquals(
            Access(false, 1),
            Access.of(pro = false, verified = true, idCard = false, license = true)
        )
        assertEquals(
            Access(false, 2),
            Access.of(pro = false, verified = true, idCard = true, license = false)
        )
        assertEquals(
            Access(true, 3),
            Access.of(pro = true, verified = true, idCard = true, license = true)
        )
    }

    @Test
    fun an_admin_phones_simulated_access_round_trips_and_reads_the_old_names() {
        for (a in listOf(Access(true, 2), Access(false, 0), Access(false, 3))) assertEquals(
            a,
            Access.decode(a.encoded())
        )
        assertEquals(Access(true, 1), Access.decode("PRO_KYC1"))
        assertEquals(null, Access.decode(""))
        assertEquals(null, Access.decode("pro:9"))
        val p = Profile(devLevel = "free:2")
        assertEquals(Access(false, 2), p.access())
        assertTrue(p.can(REGISTER_VENDOR))
        assertFalse(p.can(LIVE))
    }
}
