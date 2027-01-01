package ir.metromax.online

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** What a call to the server gave. [SessionEnded]: this phone's sign-in was replaced (the account moved to another phone). */
sealed interface ServerResult<out T> {
    data class Ok<T>(val value: T) : ServerResult<T>
    data object SessionEnded : ServerResult<Nothing>
    data object Offline : ServerResult<Nothing>
    data class Failed(val code: Int, val message: String, val retryAfter: String? = null) : ServerResult<Nothing>
}

/**
 * The online database's functions (tools/publish/schema_v2.sql), called with the app's own token. Every rule is
 * checked on the server; this only carries the calls and reads the answers.
 */
object ServerApi {
    /** Only the explicit RPC exception can retire a session. Gateway prose and retryable errors cannot. */
    internal fun isSessionRejection(status: Int, body: String): Boolean {
        if (status !in 400..499) return false
        val error = try {
            Json.parse(body) as? JsonObject ?: return false
        } catch (_: IllegalArgumentException) {
            return false
        }
        return error["code"] == JsonPrimitive("P0001") && error["message"] == JsonPrimitive("session_ended")
    }

    suspend fun call(function: String, args: JsonObject): ServerResult<JsonElement> {
        if (!OnlineDatabase.configured && function !in OnlineDatabase.accountFunctions) return ServerResult.Offline
        val response = runCatching {
            ir.metromax.monitoring.Monitor.rpc {
                OnlineDatabase.request(
                    "POST",
                    "rest/v1/rpc/$function",
                    body = args.toString()
                )
            }
        }
            .getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (it is ResponseTooLargeException) return ServerResult.Failed(it.code, "Response too large")
                return ServerResult.Offline
            }
        if (response.code in 200..299) return runCatching { ServerResult.Ok(Json.parse(response.body)) }
            .getOrElse { ServerResult.Failed(response.code, "unreadable answer") }
        if (isSessionRejection(response.code, response.body)) return ServerResult.SessionEnded
        return ServerResult.Failed(response.code, response.body.take(MAX_ERROR), response.retryAfter)
    }

    /** Preserve registration failures so first launch can distinguish network, account and service issues. */
    suspend fun register(deviceId: String, versionCode: Int, appId: String): ServerResult<Pair<Long, String>> {
        val result = call("app_register", buildJsonObject {
            put("p_device_id", deviceId)
            put("p_app_version", versionCode)
            put("p_app_id", appId)
        })
        return when (result) {
            is ServerResult.Ok -> {
                val obj = result.value as? JsonObject
                val id = (obj?.get("user_id") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                val token = (obj?.get("token") as? JsonPrimitive)?.contentOrNull
                if (id == null || id <= 0 || token.isNullOrBlank()) ServerResult.Failed(200, "Invalid registration")
                else ServerResult.Ok(id to token)
            }
            is ServerResult.Failed -> result
            ServerResult.Offline -> ServerResult.Offline
            ServerResult.SessionEnded -> ServerResult.SessionEnded
        }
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
