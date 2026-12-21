package ir.metromax.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Uses the server transport while [online] is true, otherwise the phone-only one. Both message lists
 * are merged so flipping chat_online mid-ride does not erase what was already typed.
 */
class SwitchingChatTransport(
    scope: CoroutineScope,
    private val online: () -> Boolean,
    private val whenOnline: ChatTransport,
    private val whenOffline: ChatTransport,
) : ChatTransport {
    private val _connected = MutableStateFlow(false)
    override val connected: StateFlow<Boolean> = _connected.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    init {
        scope.launch {
            combine(whenOnline.connected, whenOffline.connected) { server, _ ->
                online() && server
            }.collect { _connected.value = it }
        }
        scope.launch {
            combine(whenOnline.messages, whenOffline.messages) { a, b ->
                capPerRoom(a + b)
            }.collect { _messages.value = it }
        }
    }

    private fun current(): ChatTransport = if (online()) whenOnline else whenOffline

    override fun send(room: ChatRoom, text: String, sender: String, avatar: Int, rankTitle: String) {
        current().send(room, text, sender, avatar, rankTitle)
    }

    override fun clearAll() {
        whenOnline.clearAll()
        whenOffline.clearAll()
    }

    override fun clearRoom(roomId: String) {
        whenOnline.clearRoom(roomId)
        whenOffline.clearRoom(roomId)
    }

    override fun watching(room: ChatRoom?, onScreen: Boolean) {
        if (online()) {
            whenOnline.watching(room, onScreen)
            whenOffline.watching(null, false)
        } else {
            whenOnline.watching(null, false)
            whenOffline.watching(room, onScreen)
        }
        _connected.value = online() && whenOnline.connected.value
    }

    override fun report(message: ChatMessage) {
        if (online()) whenOnline.report(message)
    }
}
