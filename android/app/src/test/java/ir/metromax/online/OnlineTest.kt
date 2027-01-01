package ir.metromax.online

import ir.metromax.chat.ChatRoom
import ir.metromax.history.RideRecord
import ir.metromax.history.Visit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineTest {
    @Test
    fun the_servers_settings_are_read_unknown_names_ignored_and_missing_ones_defaulted() {
        val s = BaseSettings.parse(
            """[{"name":"min_version","int_value":93,"text_value":null},
            {"name":"chat_enabled","int_value":0},{"name":"maintenance","int_value":1,"text_value":"تعمیرات"},
            {"name":"something_new","int_value":5},{"int_value":7}]"""
        )
        assertEquals(93, s.minVersion)
        assertFalse(s.chatEnabled)
        assertTrue(s.gamesEnabled)
        assertFalse(s.walletEnabled)
        assertTrue(s.maintenance)
        assertEquals("تعمیرات", s.maintenanceText)
        assertEquals(5, s.int("something_new", 0))
        assertFalse(s.firebaseReports)
    }

    @Test
    fun firebaseReportsFollowTheServerSwitchAndDefaultToOff() {
        assertFalse(BaseSettings.parse("[]").firebaseReports)
        for (value in listOf("null", "true", "2", "-1", "1.0", "\"1\"")) {
            assertFalse(BaseSettings.parse("""[{"name":"firebase_reports","int_value":$value}]""").firebaseReports)
        }
        val row = """{"name":"firebase_reports","int_value":1}"""
        assertFalse(BaseSettings.parse("[$row,$row]").firebaseReports)
        assertTrue(BaseSettings.parse("""[{"name":"firebase_reports","int_value":1}]""").firebaseReports)
        assertFalse(BaseSettings.parse("""[{"name":"firebase_reports","int_value":0}]""").firebaseReports)
    }

    @Test
    fun featureRowsAreIndependentAndIncompletePoliciesStayClosed() {
        val game = ir.metromax.profile.Feature.GAMES_PLAY
        val rows = BaseSettings.parse(
            """{"settings":[{"name":"pro_for_all","int_value":1},{"name":"Skipping_pro_and_enable_pro_for_all","int_value":0}],
            "sections":[{"section_key":"Game","is_active":true,"subscription":"pro","account":"Verify_3"}],
            "plans":[{"plan_id":"one","duration_months":1,"price_toman":50000,"purchase_discount_percent":0,
                     "renewal_discount_percent":0,"is_active":true}]}"""
        )
        assertEquals(ir.metromax.profile.Need.PRO_KYC3, rows.rules[game])
        assertNull(rows.rules[ir.metromax.profile.Feature.CHAT_VIEW])
        assertFalse(rows.proForAll)
        assertTrue(BaseSettings(mapOf("pro_for_all" to 1L)).proForAll)
    }

    @Test
    fun a_damaged_answer_gives_the_apps_defaults() {
        for (bad in listOf("", "{}", "not json", "[1,2]")) {
            val s = BaseSettings.parse(bad)
            assertEquals(0, s.minVersion)
            assertTrue(s.chatEnabled)
            assertFalse(s.maintenance)
        }
    }

    @Test
    fun a_ride_goes_with_its_id_stations_and_times_and_nothing_else() {
        val ride = RideRecord(
            "a1b2", 1_764_640_000_000, 52, 66, reached = true, byBus = false,
            visits = listOf(Visit(52, 1_764_640_000_000, "tehran-1"), Visit(58, 1_764_640_120_000))
        )
        val p = RideOutbox.payload(ride)
        assertEquals("a1b2", p["id"]!!.jsonPrimitive.content)
        assertEquals(52, p["origin"]!!.jsonPrimitive.int)
        assertEquals("2025-12-02T01:46:40Z", p["started_at"]!!.jsonPrimitive.content)
        val visits = p["visits"]!!.jsonArray
        assertEquals(2, visits.size)
        assertEquals("tehran-1", visits[0].jsonObject["line_id"]!!.jsonPrimitive.content)
        assertNull(visits[1].jsonObject["line_id"])
        assertEquals(
            setOf(
                "id",
                "started_at",
                "origin",
                "destination",
                "reached",
                "by_bus",
                "visits"
            ), p.keys
        )
    }

    @Test
    fun a_chat_room_goes_to_the_server_with_its_lower_case_kind_and_the_chosen_city() {
        val train =
            ServerChatTransport.roomJson(ChatRoom("train:v2:2026-12-04:mashhad-1:r:1:12", ChatRoom.Kind.TRAIN, "mashhad-1", null, 12), "mashhad")
        assertEquals("train", train["kind"]!!.jsonPrimitive.content)
        assertEquals("mashhad", train["city_id"]!!.jsonPrimitive.content)
        assertEquals(12, train["trip_no"]!!.jsonPrimitive.int)
        assertNull(train["station_id"])
        val station = ServerChatTransport.roomJson(ChatRoom.station("2026-12-04", 7), "tehran")
        assertEquals("station", station["kind"]!!.jsonPrimitive.content)
        assertEquals(7, station["station_id"]!!.jsonPrimitive.int)
    }

    @Test
    fun the_servers_messages_are_read_and_a_damaged_row_is_left_out() {
        val rows = Json.parseToJsonElement(
            """[{"message_id":5,"alias":"مسافر","body":"سلام","mine":false,"created_at":"2026-12-04T10:00:00.5+00:00"},
            {"message_id":6,"body":"x"},
            {"message_id":7,"alias":"legacy","body":"auto","mine":null,"created_at":"2026-12-04T10:00:01+00:00"}]"""
        ) as JsonArray
        val list = ServerChatTransport.parseMessages("r", rows)
        assertEquals(1, list.size)
        assertEquals(5L, list[0].serverId)
        assertEquals(1_796_378_400_500L, list[0].sentAt)
        assertFalse(list[0].pending)
    }

    @Test
    fun ones_own_message_read_back_before_its_answer_is_not_shown_twice() {
        val waiting =
            ir.metromax.chat.ChatMessage("r", "سلام", 1, mine = true, sender = "من", pending = true)
        val other = ir.metromax.chat.ChatMessage(
            "r",
            "درود",
            2,
            mine = false,
            sender = "او",
            pending = false,
            serverId = 8
        )
        val back = waiting.copy(pending = false, serverId = 7, sentAt = 3)
        val merged = ServerChatTransport.mergeFetched(listOf(waiting), listOf(back, other))
        assertEquals(listOf(7L, 8L), merged.map { it.serverId })
        assertFalse(merged[0].pending)
        // Read back again: nothing new.
        assertEquals(merged, ServerChatTransport.mergeFetched(merged, listOf(back, other)))
    }

    @Test
    fun the_standing_reads_the_spent_points_and_the_verification() {
        val s =
            Standing.parse("""{"points":2660,"points_spent":1000,"kyc_level":1,"medals":["tehran-5g"],"rank":7,"rides":6,"in_competition":true}""")!!
        assertEquals(1660, s.pointsLeft)
        assertEquals(1, s.kycLevel)
        assertEquals(0, Standing.parse("""{"points":5}""")!!.pointsSpent)
    }

    @Test
    fun a_mission_or_quiz_point_goes_out_as_one_event_the_server_checks() {
        val m = PointsOutbox.mission("chat_daily", at = 1_796_378_400_000)
        val o = Json.parseToJsonElement(m.payload).jsonObject
        assertEquals(ir.metromax.data.outbox.OutboxType.POINTS, m.type)
        assertEquals(m.id, o["id"]!!.jsonPrimitive.content)
        assertEquals("mission", o["kind"]!!.jsonPrimitive.content)
        assertEquals("chat_daily", o["mission_id"]!!.jsonPrimitive.content)
        assertEquals("2026-12-04T10:00:00Z", o["at"]!!.jsonPrimitive.content)
        val q = Json.parseToJsonElement(PointsOutbox.quiz(4).payload).jsonObject
        assertEquals(4, q["amount"]!!.jsonPrimitive.int)
        assertFalse(m.id == PointsOutbox.mission("chat_daily").id)
    }

    @Test
    fun the_standing_tells_how_many_rides_wait_for_review() {
        assertEquals(2, Standing.parse("""{"points":5,"rides_in_review":2}""")!!.ridesInReview)
    }
}
