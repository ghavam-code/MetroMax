package ir.metromax.chat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A chat room: the people on one train (same line, same scheduled train, same day), or,
 * while the train is not identified yet, the people at one station.
 */
data class ChatRoom(val id: String, val kind: Kind, val lineId: String?, val stationId: Int?, val tripNo: Int?) {
    enum class Kind { TRAIN, STATION }

    companion object {
        fun train(day: String, lineId: String, tripNo: Int) =
            ChatRoom("train:$day:$lineId:$tripNo", Kind.TRAIN, lineId, null, tripNo)

        fun station(day: String, stationId: Int) = ChatRoom("station:$day:$stationId", Kind.STATION, null, stationId, null)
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
)

/**
 * How messages reach the other passengers. The app has no server yet, so the only
 * implementation keeps messages on the phone; a network transport plugs in here later
 * without changing the screen.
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

/** No server: messages stay on this phone, marked pending (and are logged with the ride). */
class LocalChatTransport : ChatTransport {
    override val connected: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    override fun send(room: ChatRoom, text: String, sender: String, avatar: Int, rankTitle: String) {
        val message = ChatMessage(room.id, text, System.currentTimeMillis(), mine = true, sender = sender, pending = true, avatar = avatar, rankTitle = rankTitle)
        _messages.update { capPerRoom(it + message) }
    }

    override fun clearAll() { _messages.value = emptyList() }

    override fun clearRoom(roomId: String) { _messages.update { list -> list.filter { it.roomId != roomId } } }
}
