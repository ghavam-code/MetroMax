package ir.metromax.online

import ir.metromax.data.outbox.OutboxDao
import ir.metromax.data.outbox.OutboxEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.*
import org.junit.Test

class SubmissionTest {
    private class Queue : OutboxDao {
        val records = mutableMapOf<String, OutboxEntity>()
        override suspend fun add(item: OutboxEntity) { records.putIfAbsent(item.id, item) }
        override suspend fun count() = records.size
        override suspend fun ids(owner: Long, type: String) =
            records.values.filter { it.owner == owner && it.type == type && it.rejectedAt == null }.map { it.id }
        override suspend fun next(owner: Long, type: String, now: Long, limit: Int) =
            records.values.filter { it.owner == owner && it.type == type && it.due <= now && it.rejectedAt == null }.take(limit)
        override suspend fun remove(owner: Long, ids: List<String>) {
            ids.forEach { assertEquals(owner, records.getValue(it).owner); records.remove(it) }
        }
        override suspend fun defer(owner: Long, id: String, due: Long, error: String) {
            val row = records.getValue(id)
            records[id] = row.copy(due = due, attempts = row.attempts + 1, lastError = error)
        }
        override suspend fun reject(owner: Long, id: String, reason: String, now: Long) {
            records[id] = records.getValue(id).copy(rejectedAt = now, lastError = reason)
        }
        override suspend fun bindFirstGuest(owner: Long) {
            records.replaceAll { _, row -> if (row.owner == 0L) row.copy(owner = owner) else row }
        }
    }

    private val queue = Queue()
    private var time = 10L
    private fun row(id: String, owner: Long? = 1L, type: String = "ride") =
        OutboxEntity(id, type, """{"id":"$id"}""", 1, owner = owner)
    private fun ok(body: String) = ServerResult.Ok(Json.parseToJsonElement(body))
    private fun drain(reply: suspend (JsonArray) -> ServerResult<JsonElement>) = OutboxDrain(queue, { time }, reply)

    @Test fun ambiguousAcknowledgementsStayQueued() {
        for (response in listOf("null", "[]", "{}", """{"accepted":[]}""", """{"refused":["a"]}""",
            """{"accepted":["a","a"]}""", """{"accepted":["a"],"refused":["a"]}""",
            """{"accepted":["unknown"]}""", """{"accepted":[1]}""",
            """{"version":2,"accepted":["a"],"rejected":[],"retry":[{"id":"a","reason":"busy"}]}""",
            """{"version":3,"accepted":["a"]}""")) {
            val result = Submission.parse(Json.parseToJsonElement(response), setOf("a"))
            assertTrue(response, result.accepted.isEmpty() && result.rejected.isEmpty())
        }
    }

    @Test fun batchOnlyDeletesAcceptedAndQuarantinesExplicitRejection() = runTest {
        listOf("a","b","c","d").forEach { queue.add(row(it)) }
        queue.add(row("other", 2))
        drain { ok("""{"version":2,"accepted":["a","other"],"rejected":[{"id":"b","reason":"POLICY_DENIED"}],
            "refused":["b"],"retry":[{"id":"c","reason":"TEMPORARY_SERVER_ERROR"}]}""") }.run(1,"ride")
        assertFalse("a" in queue.records)
        assertEquals(time, queue.records["b"]?.rejectedAt)
        assertEquals("POLICY_DENIED", queue.records["b"]?.lastError)
        assertEquals(0, queue.records["other"]?.attempts)
        assertEquals(listOf("c","d"), queue.next(1,"ride",Long.MAX_VALUE,10).map { it.id })
    }

    @Test fun fallbackNeverInfersAcceptance() = runTest {
        queue.add(row("a"))
        queue.add(row("b"))
        drain { items -> when {
            items.size > 1 -> ServerResult.Failed(400,"bad batch")
            "a" in items.toString() -> ok("""{"accepted":[]}""")
            else -> ok("""{"accepted":["b"],"refused":[]}""")
        } }.run(1,"ride")
        assertEquals(setOf("a"), queue.records.keys)
    }

    @Test fun temporarySingleFailureAfterBatchFailureStaysQueued() = runTest {
        for (type in listOf("ride", "points")) {
            queue.add(row("ok", type = type))
            queue.add(row(type, type = type))
            val result = drain { items ->
                when {
                    items.size > 1 -> ServerResult.Failed(400, "bad_batch")
                    "ok" in items.toString() -> ok("""{"accepted":["ok"],"refused":[]}""")
                    else -> ok("""{"version":2,"accepted":[],"rejected":[],"retry":[{"id":"$type","reason":"TEMPORARY_SERVER_ERROR"}]}""")
                }
            }.run(1, type)
            assertEquals(ServerResult.Offline, result)
            assertFalse("ok" in queue.records)
            val pending = queue.records.getValue(type)
            assertNull(pending.rejectedAt)
            assertTrue(pending.due > time)
        }
    }

    @Test fun outagesDoNotParkOrReassignRows() = runTest {
        queue.add(row("a", type="points"))
        queue.add(row("legacy", null))
        repeat(13) { attempt ->
            drain { when (attempt % 3) {
                0 -> ServerResult.Offline
                1 -> ServerResult.Failed(429, "")
                else -> ServerResult.Failed(503, "")
            } }.run(1,"points")
            val due = queue.records.getValue("a").due
            assertTrue(due > time && due - time <= 15_360_000)
            time = due
        }
        drain { error("different passenger") }.run(2,"points")
        drain { ServerResult.SessionEnded }.run(1,"points")
        try {
            drain { throw CancellationException() }.run(1,"points")
            fail("cancellation lost")
        } catch (_: CancellationException) {
            assertEquals(13, queue.records.getValue("a").attempts)
        }
        drain { ok("""{"accepted":["a"]}""") }.run(1,"points")
        assertEquals(setOf("legacy"), queue.records.keys)
    }

    @Test fun delayedProducerKeepsCapturedIdentity() {
        for (id in listOf(null, 0L, 1L)) {
            val snapshot = PassengerSnapshot()
            assertEquals(id, snapshot.resolve { id })
            assertEquals(id, snapshot.resolve { 2L })
        }
    }
}
