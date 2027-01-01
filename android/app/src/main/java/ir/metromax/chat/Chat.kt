package ir.metromax.chat

import ir.metromax.schedule.ScheduledTrain
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.TrainMovement
import kotlinx.coroutines.flow.StateFlow

/**
 * A chat room: the people on one train (same line, same scheduled train, same day), or,
 * while the train is not identified yet, the people at one station.
 */
data class ChatRoom(
    val id: String,
    val kind: Kind,
    val lineId: String?,
    val stationId: Int?,
    val tripNo: Int?,
    val destination: Int? = null,
    val expiresAt: Long? = null,
) {
    enum class Kind { TRAIN, STATION }

    /** Ignore a stale tap even if the screen was suspended at the terminal. */
    fun available(now: Long) = kind == Kind.STATION || (expiresAt != null && now < expiresAt)

    companion object {
        private const val SECOND_MS = 1000L

        /** The timetable numbers departures per pattern. Both shortcuts and the picker need the same service date. */
        fun train(now: Long, train: ScheduledTrain, days: ServiceDays = ServiceDays.at(now)): ChatRoom? {
            val pattern = train.pattern
            if (pattern.stops.size < 2) return null
            val yesterday = days.nowS < train.startS
            if (!pattern.appliesTo(if (yesterday) days.yesterday else days.today)) return null
            val elapsed = days.nowS + (if (yesterday) ServiceDays.DAY_S else 0) - train.startS
            val duration = TrainMovement.visibleFor(pattern.stops)
            if (elapsed !in 0..duration) return null
            val day = TehranClock.at(now).toLocalDate().minusDays(if (yesterday) 1L else 0L)
            val id = "train:v2:$day:${train.lineId}:${train.routeId}:${pattern.id}:${train.tripNo}"
            val expiry = (now / SECOND_MS + duration - elapsed + 1) * SECOND_MS
            return ChatRoom(id, Kind.TRAIN, train.lineId, null, train.tripNo, pattern.stops.last().stationId, expiry)
        }

        fun station(day: String, stationId: Int) =
            ChatRoom("station:$day:$stationId", Kind.STATION, null, stationId, null)
    }
}

data class ChatMessage(
    val roomId: String,
    val text: String,
    val sentAt: Long,
    /** Written on this phone. */
    val mine: Boolean,
    /** Short anonymous name of the sender (no account, no phone number). */
    val sender: String,
    /** Still only on this phone (no server to deliver it). */
    val pending: Boolean,
    /** The sender's avatar number and rank title, shown beside the message. */
    val avatar: Int = 1,
    val rankTitle: String = "",
    /** The server's number for it (null while it is only on this phone). */
    val serverId: Long? = null,
)

/**
 * How messages reach the other passengers: online/ServerChatTransport, through the server when its chat_online
 * switch is on; otherwise messages stay on the phone, marked pending.
 */
interface ChatTransport {
    /** False while messages cannot reach anybody else. */
    val connected: StateFlow<Boolean>
    val messages: StateFlow<List<ChatMessage>>
    fun send(room: ChatRoom, text: String, sender: String, avatar: Int = 1, rankTitle: String = "")

    /** Deletes every message (the ride is over). */
    fun clearAll()

    /** Deletes the messages of one room (left by the user, or replaced by another). */
    fun clearRoom(roomId: String)

    /** [room] is joined (null: none), with the chat [onScreen] or not; a network transport reads the room meanwhile. */
    fun watching(room: ChatRoom?, onScreen: Boolean) {}

    /** Someone else's message reported as offensive (only a network transport can pass it on). */
    fun report(message: ChatMessage) {}
}

/** A room never keeps more than this many recent messages: a new one pushes the oldest out. */
const val CHAT_KEEP_PER_ROOM = 99

/** [messages] with at most [CHAT_KEEP_PER_ROOM] of the newest per room, in their order (every transport uses this). */
fun capPerRoom(messages: List<ChatMessage>): List<ChatMessage> {
    val seen = HashMap<String, Int>()
    val keep = BooleanArray(messages.size)
    for (i in messages.indices.reversed()) {
        val n = (seen[messages[i].roomId] ?: 0) + 1
        seen[messages[i].roomId] = n
        keep[i] = n <= CHAT_KEEP_PER_ROOM
    }
    return messages.filterIndexed { i, _ -> keep[i] }
}
