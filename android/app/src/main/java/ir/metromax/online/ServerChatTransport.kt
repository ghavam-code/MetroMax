package ir.metromax.online

import android.util.Log
import ir.metromax.chat.ChatMessage
import ir.metromax.chat.ChatRoom
import ir.metromax.chat.ChatTransport
import ir.metromax.chat.capPerRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.OffsetDateTime

/**
 * The ride chat through the server (functions chat_send / chat_messages / chat_report_message in
 * tools/publish/schema_v2.sql), while the server's chat_online switch is on. Everyone reads ([canRead]); writing and
 * reporting need Pro and verification ([canSend]); otherwise a message stays on this phone, marked pending, as before.
 * The room is read only while one is joined (a ride, and a few minutes after it): every [POLL_SCREEN_MS] with the chat on
 * screen, every [POLL_AWAY_MS] otherwise (for the menu's unread count). Every rule is the server's.
 */
class ServerChatTransport(
    private val scope: CoroutineScope,
    private val canRead: suspend () -> Boolean,
    private val canSend: suspend () -> Boolean,
    private val token: suspend () -> String?,
    private val cityId: suspend (ChatRoom) -> String,
) : ChatTransport {
    private val _connected = MutableStateFlow(false)
    override val connected: StateFlow<Boolean> = _connected.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    /** A sent message and the room read back are merged one at a time, so one's own message is never shown twice. */
    private val merge = Mutex()
    private var poll: Job? = null

    override fun send(
        room: ChatRoom,
        text: String,
        sender: String,
        avatar: Int,
        rankTitle: String
    ) {
        if (!room.available(System.currentTimeMillis())) return
        val message = ChatMessage(
            room.id,
            text,
            System.currentTimeMillis(),
            mine = true,
            sender = sender,
            pending = true,
            avatar = avatar,
            rankTitle = rankTitle
        )
        _messages.update { capPerRoom(it + message) }
        scope.launch {
            if (!canSend()) return@launch
            val t = token() ?: return@launch
            val args = ServerApi.args(
                t,
                "p_room" to roomJson(room, cityId(room)),
                "p_alias" to JsonPrimitive(sender.take(30)),
                "p_body" to JsonPrimitive(text)
            )
            merge.withLock {
                if (!room.available(System.currentTimeMillis())) return@launch
                when (val r = ServerApi.call("chat_send", args)) {
                    is ServerResult.Ok -> {
                        if (!room.available(System.currentTimeMillis())) return@launch
                        val o = r.value.jsonObject
                        val id = o["message_id"]?.jsonPrimitive?.longOrNull
                        _connected.value = true
                        if (o["ok"]?.jsonPrimitive?.booleanOrNull == true && id != null) {
                            _messages.update { list ->
                                // Read back already (a poll in between): keep that copy only.
                                if (list.any { it.serverId == id }) list.filter { it !== message }
                                else list.map {
                                    if (it === message) it.copy(
                                        pending = false,
                                        serverId = id
                                    ) else it
                                }
                            }
                        } else {
                            // Kept on the phone, marked pending (the screen has no place for the reason yet).
                            Log.w(
                                TAG,
                                "message refused: ${o["reason"]?.jsonPrimitive?.contentOrNull}"
                            )
                        }
                    }

                    ServerResult.SessionEnded, ServerResult.Offline, is ServerResult.Failed -> _connected.value =
                        false
                }
            }
        }
    }

    override fun watching(room: ChatRoom?, onScreen: Boolean) {
        poll?.cancel()
        poll = null
        _connected.value = false
        if (room == null || !room.available(System.currentTimeMillis())) return
        poll = scope.launch {
            var after = 0L
            while (isActive && room.available(System.currentTimeMillis())) {
                val cutoff = System.currentTimeMillis() - RETENTION_MS
                _messages.update { rows -> rows.filter { it.sentAt > cutoff } }
                if (canRead()) after = fetch(room, after) else _connected.value = false
                delay(if (onScreen) POLL_SCREEN_MS else POLL_AWAY_MS)
            }
        }
    }

    private suspend fun fetch(room: ChatRoom, after: Long): Long {
        val t = token() ?: return after
        if (!room.available(System.currentTimeMillis())) return after
        val r = ServerApi.call(
            "chat_messages",
            ServerApi.args(t, "p_room" to JsonPrimitive(room.id), "p_after" to JsonPrimitive(after))
        )
        if (!room.available(System.currentTimeMillis())) return after
        if (r !is ServerResult.Ok) {
            _connected.value = false; return after
        }
        _connected.value = true
        val rows = r.value as? JsonArray ?: return after
        val fresh = parseMessages(room.id, rows)
        // Advance over old automatic replies too, even if the whole page consisted of them.
        val cursor = rows.maxOfOrNull { row ->
            ((row as? JsonObject)?.get("message_id") as? JsonPrimitive)?.longOrNull ?: after
        } ?: after
        if (fresh.isEmpty()) return cursor
        merge.withLock {
            if (room.available(System.currentTimeMillis()) && kotlinx.coroutines.currentCoroutineContext().isActive) {
                _messages.update { list -> mergeFetched(list, fresh) }
            }
        }
        return cursor
    }

    override fun report(message: ChatMessage) {
        val id = message.serverId ?: return
        // Gone from the reporter's screen at once; hidden for everybody when enough people reported it.
        _messages.update { list -> list.filter { it.serverId != id } }
        scope.launch {
            if (!canSend()) return@launch
            val t = token() ?: return@launch
            val r = ServerApi.call(
                "chat_report_message",
                ServerApi.args(
                    t,
                    "p_message" to JsonPrimitive(id),
                    "p_reason" to JsonPrimitive("user")
                )
            )
            if (r !is ServerResult.Ok) Log.w(TAG, "report not sent: $r")
        }
    }

    override fun clearAll() {
        _messages.value = emptyList()
    }

    override fun clearRoom(roomId: String) {
        _messages.update { list -> list.filter { it.roomId != roomId } }
    }

    companion object {
        private const val RETENTION_MS = 15 * 60_000L
        private const val TAG = "ServerChat"
        const val POLL_SCREEN_MS = 6_000L
        const val POLL_AWAY_MS = 30_000L

        /** The room as chat_send takes it (the server's room kinds are lower case). */
        fun roomJson(room: ChatRoom, cityId: String): JsonObject = buildJsonObject {
            put("room_id", room.id)
            put("kind", room.kind.name.lowercase())
            put("city_id", cityId)
            room.lineId?.let { put("line_id", it) }
            room.tripNo?.let { put("trip_no", it) }
            room.stationId?.let { put("station_id", it) }
        }

        /**
         * The room read back, added to [list]: a message already held is not added again, and one's own message that is
         * still waiting for chat_send's answer takes the server's copy (its id) instead of appearing twice.
         */
        fun mergeFetched(list: List<ChatMessage>, fresh: List<ChatMessage>): List<ChatMessage> {
            val known = list.mapNotNull { it.serverId }.toHashSet()
            var result = list
            for (m in fresh) {
                if (m.serverId in known) continue
                val waiting =
                    if (m.mine) result.indexOfFirst { it.mine && it.serverId == null && it.roomId == m.roomId && it.text == m.text } else -1
                result = if (waiting >= 0) result.toMutableList()
                    .also { it[waiting] = it[waiting].copy(pending = false, serverId = m.serverId) }
                else result + m
            }
            return capPerRoom(result)
        }

        /** chat_messages' answer; a row that cannot be read is left out. */
        fun parseMessages(roomId: String, rows: JsonArray): List<ChatMessage> =
            rows.mapNotNull { row ->
                runCatching {
                    val o = row.jsonObject
                    // SQL mine = (user_id = viewer): explicit null identifies legacy server companions.
                    if (o["mine"] == JsonNull) return@mapNotNull null
                    ChatMessage(
                        roomId = roomId,
                        text = o["body"]!!.jsonPrimitive.content,
                        sentAt = OffsetDateTime.parse(o["created_at"]!!.jsonPrimitive.content)
                            .toInstant().toEpochMilli(),
                        mine = o["mine"]?.jsonPrimitive?.booleanOrNull == true,
                        sender = o["alias"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        pending = false,
                        serverId = o["message_id"]!!.jsonPrimitive.longOrNull!!,
                    )
                }.getOrNull()
            }
    }
}
