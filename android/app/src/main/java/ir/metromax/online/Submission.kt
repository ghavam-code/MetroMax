package ir.metromax.online

import ir.metromax.data.outbox.OutboxDao
import ir.metromax.data.outbox.OutboxEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Only explicit, unique acknowledgements for this request can change its records. */
internal data class Submission(val accepted: List<String>, val rejected: Map<String, String>) {
    companion object {
        private val empty = Submission(emptyList(), emptyMap())
        private val reasons = setOf("INVALID_PAYLOAD", "POLICY_DENIED", "INVALID_TIME", "ID_CONFLICT")

        private fun text(field: JsonElement?) = (field as? JsonPrimitive)?.takeIf { it.isString }?.content

        fun parse(value: JsonElement, submitted: Set<String>): Submission {
            val obj = value as? JsonObject ?: return empty
            val v2 = obj["version"] == JsonPrimitive(2)
            if (!v2 && listOf("version", "rejected", "retry").any(obj::containsKey)) return empty
            val ids = mutableListOf<String>()
            val accepted = (obj["accepted"] as? JsonArray ?: return empty).map { text(it) ?: return empty }
            ids.addAll(accepted)
            val rejected = mutableMapOf<String, String>()
            if (v2) {
                for (category in listOf("rejected", "retry")) {
                    for (entry in obj[category] as? JsonArray ?: return empty) {
                        val record = entry as? JsonObject ?: return empty
                        val id = text(record["id"]) ?: return empty
                        val reason = text(record["reason"]) ?: return empty
                        ids += id
                        if (category == "rejected" && reason in reasons) rejected[id] = reason
                    }
                }
            }
            if ("refused" in obj) {
                val legacy = (obj["refused"] as? JsonArray ?: return empty).map { text(it) ?: return empty }
                if (!v2) ids.addAll(legacy)
                else if (legacy.any { it !in rejected } || legacy.distinct().size != legacy.size) return empty
            }
            val counts = ids.groupingBy { it }.eachCount()
            fun unique(id: String) = id in submitted && counts[id] == 1
            return Submission(accepted.filter(::unique), rejected.filterKeys(::unique))
        }
    }
}

/** Delay unresolved items durably so a broken record cannot monopolize the front of the queue. */
internal class OutboxDrain(
    private val dao: OutboxDao,
    private val now: () -> Long = System::currentTimeMillis,
    private val send: suspend (JsonArray) -> ServerResult<JsonElement>,
) {
    suspend fun run(owner: Long, type: String): ServerResult<Unit> {
        val start = now()
        var pending = false
        repeat(MAX_BATCHES) {
            val rows = dao.next(owner, type, start, BATCH)
            if (rows.isEmpty()) return if (pending) ServerResult.Offline else ServerResult.Ok(Unit)
            val valid = rows.mapNotNull { row ->
                val body = try {
                    Json.parseToJsonElement(row.payload) as? JsonObject
                } catch (_: IllegalArgumentException) {
                    null
                }
                if (body != null && body["id"] == JsonPrimitive(row.id)) row to body
                else {
                    defer(owner, row, "LOCAL_PAYLOAD")
                    pending = true
                    null
                }
            }
            if (valid.isEmpty()) return@repeat
            val response = send(JsonArray(valid.map { it.second }))
            if (response is ServerResult.Failed && response.code in SPLIT_CODES && valid.size > 1) {
                for ((row, body) in valid) {
                    val single = send(JsonArray(listOf(body)))
                    if (single == ServerResult.SessionEnded) return ServerResult.SessionEnded
                    if (!apply(owner, listOf(row), single)) pending = true
                    if (single == ServerResult.Offline ||
                        single is ServerResult.Failed && single.code !in SPLIT_CODES
                    ) return ServerResult.Offline
                }
                return@repeat
            }
            if (response == ServerResult.SessionEnded) return ServerResult.SessionEnded
            if (!apply(owner, valid.map { it.first }, response)) pending = true
            if (response !is ServerResult.Ok) return ServerResult.Offline
        }
        return ServerResult.Offline
    }

    /** Batch and single retries use the same fail-closed classification. */
    private suspend fun apply(owner: Long, rows: List<OutboxEntity>, response: ServerResult<JsonElement>): Boolean {
        val ids = rows.map { it.id }.toSet()
        val ack = (response as? ServerResult.Ok)?.let { Submission.parse(it.value, ids) }
        if (ack != null && ack.accepted.isNotEmpty()) dao.remove(owner, ack.accepted)
        var complete = true
        for (row in rows) {
            if (ack != null && row.id in ack.accepted) continue
            val reason = ack?.rejected?.get(row.id)
            if (reason != null) dao.reject(owner, row.id, reason, now())
            else {
                defer(owner, row, "UNCONFIRMED")
                complete = false
            }
        }
        return complete
    }

    private suspend fun defer(owner: Long, row: OutboxEntity, reason: String) {
        dao.defer(owner, row.id, now() + (BASE_MS shl row.attempts.coerceIn(0, MAX_SHIFT)), reason)
    }

    private companion object {
        val SPLIT_CODES = setOf(400, 413, 422)
        const val BASE_MS = 30_000L
        const val MAX_SHIFT = 9
        const val BATCH = 50
        const val MAX_BATCHES = 10
    }
}
