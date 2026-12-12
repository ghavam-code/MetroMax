package ir.metromax.ui

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.online.ServerApi
import ir.metromax.online.ServerResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Two independent network clients meet in a disposable QA room. The peer fixture supplies a short-lived test token. */
class RoomPeerPhoneTest {
    @Test
    fun exchangeWithIndependentPeer() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val token = args.getString("qa_token").orEmpty()
        val room = args.getString("qa_room").orEmpty()
        assumeTrue(token.isNotEmpty() && room.startsWith("qa-"))
        suspend fun call(name: String, payload: JsonObject): JsonElement {
            val result =
                ServerApi.call(name, JsonObject(payload + ("p_token" to JsonPrimitive(token))))
            check(result is ServerResult.Ok) { "RPC failed: " + name }
            return result.value
        }

        val sent = call("chat_send", buildJsonObject {
            put(
                "p_room",
                buildJsonObject {
                    put("room_id", room); put("kind", "station"); put(
                    "city_id",
                    "tehran"
                )
                })
            put("p_alias", "QA"); put("p_body", "phone")
        }).jsonObject
        assertTrue(sent.getValue("ok").jsonPrimitive.boolean)
        val first = sent.getValue("message_id").jsonPrimitive.long
        withTimeout(90000) {
            do {
                val replies = call(
                    "chat_messages",
                    buildJsonObject { put("p_room", room); put("p_after", first) }).jsonArray
                if (replies.any { it.jsonObject["body"]?.jsonPrimitive?.content == "peer" }) break
                delay(1200)
            } while (true)
        }
        val replay = call(
            "chat_messages",
            buildJsonObject { put("p_room", room); put("p_after", 0) }).jsonArray
        val rows = replay.map { it.jsonObject }
        assertEquals(rows.size, rows.map { it.getValue("message_id") }.distinct().size)
        assertEquals(1, rows.count { it["body"]?.jsonPrimitive?.content == "phone" })
        assertEquals(1, rows.count { it["body"]?.jsonPrimitive?.content == "peer" })
        assertEquals(1, rows.count { it["mine"]?.jsonPrimitive?.booleanOrNull == true })
    }
}
