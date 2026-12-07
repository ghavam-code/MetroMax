package ir.metromax.online

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The server's settings (table base_setting: one row per setting, owner Dec 2026). A name the app does not know is
 * ignored and a row that is missing falls back to the app's own default, so the server can never break the app.
 */
data class BaseSettings(private val ints: Map<String, Long> = emptyMap(), private val texts: Map<String, String> = emptyMap()) {
    val minVersion: Int get() = int(MIN_VERSION, 0).toInt()
    val chatEnabled: Boolean get() = int(CHAT_ENABLED, 1) != 0L
    val gamesEnabled: Boolean get() = int(GAMES_ENABLED, 1) != 0L
    val walletEnabled: Boolean get() = int(WALLET_ENABLED, 0) != 0L
    val maintenance: Boolean get() = int(MAINTENANCE, 0) != 0L
    val maintenanceText: String get() = texts[MAINTENANCE].orEmpty()
    /** The free period: the Pro features for everyone (verifying still needs a bought subscription). */
    val proForAll: Boolean get() = int(PRO_FOR_ALL, 0) != 0L

    fun int(name: String, default: Long): Long = ints[name] ?: default

    companion object {
        const val MIN_VERSION = "min_version"
        const val CHAT_ENABLED = "chat_enabled"
        const val GAMES_ENABLED = "games_enabled"
        const val WALLET_ENABLED = "wallet_enabled"
        const val MAINTENANCE = "maintenance"
        const val PRO_FOR_ALL = "pro_for_all"
        /** 1: chat goes through the server (0: kept on the phone). */
        const val CHAT_ONLINE = "chat_online"

        private val json = Json { ignoreUnknownKeys = true }

        /** The rows as PostgREST returns them; a damaged answer gives the defaults. */
        fun parse(text: String): BaseSettings = runCatching {
            val rows = json.parseToJsonElement(text) as JsonArray
            val ints = HashMap<String, Long>()
            val texts = HashMap<String, String>()
            for (row in rows) {
                val o = row.jsonObject
                val name = o["name"]?.jsonPrimitive?.contentOrNull ?: continue
                o["int_value"]?.jsonPrimitive?.longOrNull?.let { ints[name] = it }
                o["text_value"]?.jsonPrimitive?.contentOrNull?.let { texts[name] = it }
            }
            BaseSettings(ints, texts)
        }.getOrDefault(BaseSettings())
    }
}
