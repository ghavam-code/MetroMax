package ir.metromax.chat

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
    val tripNo: Int?
) {
    enum class Kind { TRAIN, STATION }

    companion object {
        fun train(day: String, lineId: String, tripNo: Int) =
            ChatRoom("train:$day:$lineId:$tripNo", Kind.TRAIN, lineId, null, tripNo)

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
