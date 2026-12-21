package ir.metromax.profile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns the server's [redeem_invite] JSON into an [AccountResult], so the UI can map each reason without
 * talking to the network in tests.
 */
object InviteRedeem {
    fun result(answer: JsonObject): AccountResult {
        if (answer["ok"]?.jsonPrimitive?.booleanOrNull == true) return AccountResult.Ok
        val reason = answer["reason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return AccountResult.Failed(reason.ifBlank { "server" })
    }

    fun result(text: String): AccountResult = runCatching {
        result(Json.parseToJsonElement(text) as JsonObject)
    }.getOrElse { AccountResult.Failed("server") }
}
