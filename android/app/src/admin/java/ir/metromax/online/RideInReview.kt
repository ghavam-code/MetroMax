package ir.metromax.online

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A ride the server found odd (function rides_in_review): it earns nothing until an administrator decides. */
data class RideInReview(
    val rideId: String,
    val userId: Long,
    val startedAt: String,
    val doubt: String,
    val visits: Int,
    val stations: String
) {
    companion object {
        /** The server's list; [time] formats the start (Tehran, Jalali) as the data viewer does. */
        fun parse(body: String, time: (JsonPrimitive) -> String): List<RideInReview> =
            (OnlineDataProtocol.json.parseToJsonElement(body) as JsonArray).map { row ->
                val o = row.jsonObject
                RideInReview(
                    rideId = o.getValue("ride_id").jsonPrimitive.content,
                    userId = o.getValue("user_id").jsonPrimitive.content.toLong(),
                    startedAt = time(o.getValue("started_at").jsonPrimitive),
                    doubt = o["doubt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    visits = o["visits"]?.jsonPrimitive?.intOrNull ?: 0,
                    stations = o["stations"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
    }
}
