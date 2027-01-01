package ir.metromax.chat

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.tracking.contract.TrackingState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

/** Only the disposable emulator is allowed. No account, ride or network. */
class TrainExpiry182Test {
    private class Watch : ChatTransport {
        override val connected = MutableStateFlow(false)
        override val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
        val watching = MutableStateFlow<ChatRoom?>(null)
        override fun watching(room: ChatRoom?, onScreen: Boolean) { watching.value = room }
        override fun send(room: ChatRoom, text: String, sender: String, avatar: Int, rankTitle: String) = Unit
        override fun clearRoom(roomId: String) { messages.update { rows -> rows.filterNot { it.roomId == roomId } } }
        override fun clearAll() { messages.value = emptyList() }
    }

    @Test fun oldTimerDoesNotClearNewRoomAndExpiryResetsBadge() = runBlocking {
        org.junit.Assume.assumeTrue(android.os.Build.MODEL.contains("sdk", ignoreCase = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("fixture") == "Metro182QA")
        val testContext = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ChatRoomStore(testContext)
        val transport = Watch()
        val hub = ChatHub(scope, MutableStateFlow(TrackingState(trackingOn = true)), store, transport, flowOf(true))
        try {
            withTimeout(20_000) {
                val now = System.currentTimeMillis()
                val a = ChatRoom("train:v2:a", ChatRoom.Kind.TRAIN, "L", null, 2, expiresAt = now + 4000)
                val b = a.copy(id = "train:v2:b", expiresAt = now + 8500)
                store.join(a)
                hub.start()
                store.joined.first { it == null }
                hub.screenShown(true)
                hub.select(a)
                transport.watching.first { it == a }
                hub.select(b)
                transport.watching.first { it == b }
                hub.screenShown(false)
                delay(4100)
                assertEquals(b, hub.joined.value)
                transport.messages.value = listOf(ChatMessage(b.id, "test", System.currentTimeMillis(), false, "Test", false))
                hub.unread.first { it == 1 }
                hub.joined.first { it == null }
                transport.watching.first { it == null }
                hub.unread.first { it == 0 }
                assertTrue(transport.messages.value.isEmpty())
                hub.screenShown(true)
                hub.select(b)
                assertNull(hub.joined.value)
            }
        } finally {
            scope.cancel()
        }
    }
}
