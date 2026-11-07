package ir.metroyab.chat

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
}

/** No server: messages stay on this phone, marked pending (and are logged with the ride). */
class LocalChatTransport : ChatTransport {
    override val connected: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    override fun send(room: ChatRoom, text: String, sender: String, avatar: Int, rankTitle: String) {
        val message = ChatMessage(room.id, text, System.currentTimeMillis(), mine = true, sender = sender, pending = true, avatar = avatar, rankTitle = rankTitle)
        _messages.update { (it + message).takeLast(MAX_KEPT) }
    }

    private companion object {
        const val MAX_KEPT = 500
    }
}
