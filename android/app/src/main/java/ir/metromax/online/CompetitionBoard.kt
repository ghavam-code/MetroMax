package ir.metromax.online

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
/** One row of the live champions board from [competition_top]. */
data class BoardEntry(
    val place: Int,
    val name: String,
    val avatarId: Int,
    val points: Int,
    val rank: Int,
    val me: Boolean,
)

/**
 * Parses the server's top list. Pure so a unit test can cover the JSON without a network.
 */
object CompetitionBoard {
    const val LIMIT = 100

    fun parse(text: String): List<BoardEntry> = runCatching {
        val root = Json.parseToJsonElement(text)
        val rows = when (root) {
            is JsonArray -> root
            is JsonObject -> root["entries"] as? JsonArray ?: return emptyList()
            else -> return emptyList()
        }
        rows.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val place = o["place"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val points = o["points"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val rank = o["rank"]?.jsonPrimitive?.intOrNull ?: 1
            val avatar = o["avatar_id"]?.jsonPrimitive?.intOrNull ?: 1
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            BoardEntry(
                place = place,
                name = name,
                avatarId = avatar.coerceIn(1, 99),
                points = points.coerceAtLeast(0),
                rank = rank.coerceIn(1, 100),
                me = o["me"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }
    }.getOrDefault(emptyList())
}
