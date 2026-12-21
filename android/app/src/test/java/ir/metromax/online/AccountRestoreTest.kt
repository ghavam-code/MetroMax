package ir.metromax.online

import ir.metromax.missions.MissionProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRestoreTest {
    @Test
    fun restore_reads_the_account_and_not_a_ride_list() {
        val restored = AccountRestore.parse(
            """{"first_name":"سارا","last_name":"محمدی","avatar_id":3,"kyc_level":1,
               "mobile":"09120000000","national_code":"0013542419","invite_code":"ABC234",
               "quiz_points":8,"quiz_correct":2,"mission_points":10,
               "missions":[{"mission_id":"chat_daily","period_key":"2026-12-22","progress":2,"claimed":false}],
               "stations":[1,2],"medals":["tehran-5g"]}"""
        )!!
        assertEquals("سارا", restored.firstName)
        assertEquals("محمدی", restored.lastName)
        assertEquals(setOf(1, 2), restored.stations)
        assertEquals(1, restored.missions.size)
        assertTrue(AccountRestore.parse("""{"stations":[4]}""")!!.stations == setOf(4))
    }

    @Test
    fun stamps_and_missions_keep_both_the_phone_and_the_server() {
        assertEquals(setOf(1, 2, 3), CollectionRestore.visited(setOf(3), setOf(1, 2)))
        val merged = CollectionRestore.missions(
            mapOf("chat_daily" to MissionProgress("2026-12-22", 1, false)),
            listOf(RestoredMission("chat_daily", "2026-12-22", 2, true)),
        )
        assertEquals(2, merged.getValue("chat_daily").count)
        assertTrue(merged.getValue("chat_daily").claimed)
    }

    @Test
    fun the_headline_is_the_server_and_waiting_is_only_what_is_unsent() {
        assertEquals(120, ShownPoints.main(120))
        assertEquals(0, ShownPoints.main(null))
        assertEquals(14, ShownPoints.waiting(10, 8, 4, 10, 10))
    }
}
