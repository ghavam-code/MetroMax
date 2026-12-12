package ir.metromax.online

import ir.metromax.security.Signatures
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The subscription end the server signed (function app_entitlement). It is believed only when the signature checks
 * out for this user, so it cannot be made up or stretched on the phone, and only for [RECHECK_MS] after the server
 * gave it (offline longer than that, the server is asked again; docs/DATABASE_DESIGN.md §1).
 */
data class Entitlement(
    val userId: Long,
    val proUntilMs: Long,
    val serverTimeMs: Long,
    val signature: String
) {
    val message: String get() = "metromax-entitlement-v1|$userId|$proUntilMs|$serverTimeMs"

    /** The Pro end it proves for [user] at [now], or null when it proves nothing. */
    fun proUntil(
        user: Long?,
        now: Long,
        verify: (String, String) -> Boolean = Signatures::verify
    ): Long? = when {
        user == null || user != userId -> null
        !verify(message, signature) -> null
        // A clock set back before the server's time, or a copy kept too long, proves nothing.
        now < serverTimeMs - CLOCK_SLACK_MS || now > serverTimeMs + RECHECK_MS -> null
        proUntilMs <= now -> null
        else -> proUntilMs
    }

    /**
     * The subscription end the server holds for [user], even one already past (so an ended Pro ends on the phone too),
     * or null when this copy proves nothing (another user, a bad signature, a set-back clock, too old).
     */
    fun verifiedUntil(
        user: Long?,
        now: Long,
        verify: (String, String) -> Boolean = Signatures::verify
    ): Long? = when {
        user == null || user != userId -> null
        !verify(message, signature) -> null
        now < serverTimeMs - CLOCK_SLACK_MS || now > serverTimeMs + RECHECK_MS -> null
        else -> proUntilMs
    }

    companion object {
        const val RECHECK_MS = 30L * 24 * 3600 * 1000
        private const val CLOCK_SLACK_MS = 3600 * 1000L

        fun parse(text: String): Entitlement? = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            if (o["ok"]?.jsonPrimitive?.booleanOrNull != true) return null
            Entitlement(
                o["user_id"]!!.jsonPrimitive.longOrNull!!,
                o["pro_until_ms"]!!.jsonPrimitive.longOrNull!!,
                o["server_time_ms"]!!.jsonPrimitive.longOrNull!!,
                o["signature"]!!.jsonPrimitive.contentOrNull!!,
            )
        }.getOrNull()
    }
}
