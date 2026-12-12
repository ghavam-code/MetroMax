package ir.metromax.missions

import ir.metromax.profile.Access
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class MissionEngineTest {
    private val tehran = ZoneId.of("Asia/Tehran")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, tehran).toInstant().toEpochMilli()

    private val noon = at(2026, 11, 9)
    private val chatDaily = Missions.byId("chat_daily")!!
    private val chatWeekly = Missions.byId("chat_weekly")!!

    private fun chats(
        state: MissionState,
        n: Int,
        now: Long,
        level: Access = Access(true, 1),
        from: Int = 0
    ): MissionState =
        (from until from + n).fold(state) { s, i ->
            MissionEngine.record(
                s,
                MissionKind.CHAT_MESSAGE,
                "m$i",
                level,
                now
            )
        }

    @Test
    fun progress_counts_up_to_the_target_and_no_further() {
        val s = chats(MissionState(), 10, noon)
        val v = MissionEngine.view(s, chatDaily, Access(true, 1), noon)
        assertEquals(chatDaily.target, v.count)
        assertTrue(v.claimable)
    }

    @Test
    fun the_same_event_is_never_counted_twice() {
        var s = MissionState()
        repeat(5) {
            s = MissionEngine.record(s, MissionKind.CHAT_MESSAGE, "same", Access(true, 1), noon)
        }
        assertEquals(1, MissionEngine.view(s, chatDaily, Access(true, 1), noon).count)
    }

    @Test
    fun a_daily_mission_starts_over_the_next_tehran_day_but_a_weekly_one_does_not() {
        val s = chats(MissionState(), 3, noon)
        val tomorrow = at(2026, 11, 10)
        assertEquals(0, MissionEngine.view(s, chatDaily, Access(true, 1), tomorrow).count)
        assertEquals(3, MissionEngine.view(s, chatWeekly, Access(true, 1), tomorrow).count)
        // Late evening Tehran is still the same day, whatever UTC says.
        assertEquals(
            3,
            MissionEngine.view(s, chatDaily, Access(true, 1), at(2026, 11, 9, 23)).count
        )
    }

    @Test
    fun a_mission_is_claimed_once_per_period() {
        val s = chats(MissionState(), 3, noon)
        val (afterClaim, points) = MissionEngine.claim(s, chatDaily, Access(true, 1), noon)!!
        assertEquals(chatDaily.points, points)
        assertNull(MissionEngine.claim(afterClaim, chatDaily, Access(true, 1), noon))
        // More messages the same day do not unclaim or double it.
        val more = chats(afterClaim, 5, noon, from = 100)
        assertTrue(MissionEngine.view(more, chatDaily, Access(true, 1), noon).claimed)
        // The next day it can be earned again.
        val next = at(2026, 11, 10)
        val again = chats(more, 3, next, from = 200)
        assertNotNull(MissionEngine.claim(again, chatDaily, Access(true, 1), next))
    }

    @Test
    fun an_unfinished_mission_cannot_be_claimed() {
        val s = chats(MissionState(), 2, noon)
        assertNull(MissionEngine.claim(s, chatDaily, Access(true, 1), noon))
    }

    @Test
    fun a_role_below_the_missions_level_gets_no_progress_and_no_claim() {
        val pay = Missions.byId("wallet_weekly")!!
        // Wallet payment needs level 1 AND the server: nothing counts today, whatever the role.
        val s = MissionEngine.record(
            MissionState(),
            MissionKind.WALLET_PAY,
            "p1",
            Access(true, 3),
            noon
        )
        assertEquals(0, MissionEngine.view(s, pay, Access(true, 3), noon).count)
        assertFalse(MissionEngine.view(s, pay, Access(true, 3), noon).claimable)
        // A mission with no server need, for a role that lacks its feature level, is locked.
        val locked = Missions.all.map { it.copy(needsServer = false) }
        val s2 = MissionEngine.record(
            MissionState(),
            MissionKind.WALLET_PAY,
            "p2",
            Access(true, 0),
            noon,
            locked
        )
        assertEquals(
            0,
            MissionEngine.view(
                s2,
                locked.first { it.id == "wallet_weekly" },
                Access(true, 0),
                noon
            ).count
        )
        val s4 = MissionEngine.record(
            MissionState(),
            MissionKind.WALLET_PAY,
            "p4",
            Access(false, 1),
            noon,
            locked
        )
        assertEquals(
            1,
            MissionEngine.view(
                s4,
                locked.first { it.id == "wallet_weekly" },
                Access(false, 1),
                noon
            ).count
        )
        val s3 = MissionEngine.record(
            MissionState(),
            MissionKind.WALLET_PAY,
            "p3",
            Access(true, 1),
            noon,
            locked
        )
        assertEquals(
            1,
            MissionEngine.view(
                s3,
                locked.first { it.id == "wallet_weekly" },
                Access(true, 1),
                noon
            ).count
        )
    }

    @Test
    fun chat_and_game_missions_need_pro_and_the_first_verification_step() {
        // Taking part in the chat needs level 1, so a normal or plain Pro user earns nothing from it.
        for (level in listOf(Access(false, 0), Access(true, 0), Access(false, 3))) {
            val s = chats(MissionState(), 3, noon, level)
            assertEquals(0, MissionEngine.view(s, chatDaily, level, noon).count)
            assertFalse(MissionEngine.view(s, chatDaily, level, noon).unlocked)
        }
        assertTrue(
            MissionEngine.view(
                chats(MissionState(), 3, noon),
                chatDaily,
                Access(true, 1),
                noon
            ).claimable
        )
    }

    @Test
    fun the_list_of_seen_events_stays_small() {
        val s = chats(MissionState(), 1000, noon)
        assertTrue(s.seen.size <= 300)
    }

    @Test
    fun every_mission_has_a_positive_target_and_points_and_unique_ids() {
        assertEquals(Missions.all.size, Missions.all.map { it.id }.toSet().size)
        Missions.all.forEach { assertTrue(it.id, it.target > 0 && it.points > 0) }
    }
}
