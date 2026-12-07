package ir.metromax.online

import ir.metromax.data.outbox.OutboxEntity
import ir.metromax.data.outbox.OutboxType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID

/**
 * Points earned on the phone outside rides (owner, Dec 2026: they count on the server too): a claimed mission and a
 * right answer in the train quiz, each one event the server checks and pays itself (function submit_points: a
 * mission once per period by its own table, a quiz answer within its cap). The id is made here, so sending twice is
 * harmless.
 */
object PointsOutbox {
    fun mission(missionId: String, at: Long = System.currentTimeMillis()): OutboxEntity =
        item(buildJsonObject { put("kind", "mission"); put("mission_id", missionId) }, at)

    fun quiz(points: Int, at: Long = System.currentTimeMillis()): OutboxEntity =
        item(buildJsonObject { put("kind", "quiz"); put("amount", points) }, at)

    private fun item(body: JsonObject, at: Long): OutboxEntity {
        val id = UUID.randomUUID().toString()
        val payload = buildJsonObject {
            put("id", id)
            put("at", Instant.ofEpochMilli(at).toString())
            body.forEach { (k, v) -> put(k, v) }
        }
        return OutboxEntity(id, OutboxType.POINTS, payload.toString(), at)
    }
}
