package ir.metromax.online

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** What a call to the server gave. [SessionEnded]: this phone's sign-in was replaced (the account moved to another phone). */
sealed interface ServerResult<out T> {
    data class Ok<T>(val value: T) : ServerResult<T>
    data object SessionEnded : ServerResult<Nothing>
    data object Offline : ServerResult<Nothing>
    data class Failed(val code: Int, val message: String) : ServerResult<Nothing>
}

/**
 * The online database's functions (tools/publish/schema_v2.sql), called with the app's own token. Every rule is
 * checked on the server; this only carries the calls and reads the answers.
 */
object ServerApi {
    suspend fun call(function: String, args: JsonObject): ServerResult<JsonElement> {
        if (!OnlineDatabase.configured) return ServerResult.Offline
        val response = runCatching {
            OnlineDatabase.request(
                "POST",
                "rest/v1/rpc/$function",
                body = args.toString()
            )
        }
            .getOrElse { return ServerResult.Offline }
        if (response.code in 200..299) return runCatching { ServerResult.Ok(Json.parse(response.body)) }
            .getOrElse { ServerResult.Failed(response.code, "unreadable answer") }
        if ("session_ended" in response.body) return ServerResult.SessionEnded
        return ServerResult.Failed(response.code, response.body.take(MAX_ERROR))
    }

    /**
     * This phone's guest account (a new one, or the one this phone and edition had before, when the app is installed
     * again); null when the server could not be reached.
     */
    suspend fun register(deviceId: String, versionCode: Int, appId: String): Pair<Long, String>? =
        (call(
            "app_register",
            buildJsonObject {
                put("p_device_id", deviceId); put(
                "p_app_version",
                versionCode
            ); put("p_app_id", appId)
            })
                as? ServerResult.Ok)
            ?.value?.jsonObject?.let { o ->
                val id = o["user_id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return null
                val token = o["token"]?.jsonPrimitive?.contentOrNull ?: return null
                id to token
            }

    fun args(token: String, vararg pairs: Pair<String, JsonElement>): JsonObject = buildJsonObject {
        put("p_token", JsonPrimitive(token))
        pairs.forEach { (k, v) -> put(k, v) }
    }

    private const val MAX_ERROR = 300

    private object Json {
        private val reader = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        fun parse(text: String): JsonElement = reader.parseToJsonElement(text)
    }
}
