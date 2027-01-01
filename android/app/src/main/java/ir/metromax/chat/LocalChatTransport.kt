package ir.metromax.chat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Ride chat that never leaves this phone: used while the server's chat_online switch is off. Every
 * message stays [ChatMessage.pending] so the screen can show they did not reach other passengers.
 */
class LocalChatTransport : ChatTransport {
    private val _connected = MutableStateFlow(false)
    override val connected: StateFlow<Boolean> = _connected.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    override fun send(
        room: ChatRoom,
        text: String,
        sender: String,
        avatar: Int,
        rankTitle: String,
    ) {
        val body = text.trim()
        if (body.isEmpty() || !room.available(System.currentTimeMillis())) return
        _messages.update {
            capPerRoom(
                it + ChatMessage(
                    roomId = room.id,
                    text = body,
                    sentAt = System.currentTimeMillis(),
                    mine = true,
                    sender = sender,
                    pending = true,
                    avatar = avatar,
                    rankTitle = rankTitle,
                ),
            )
        }
    }

    override fun clearAll() {
        _messages.value = emptyList()
    }

    override fun clearRoom(roomId: String) {
        _messages.update { list -> list.filterNot { it.roomId == roomId } }
    }
}
