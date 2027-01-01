package ir.metromax.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class LocalChatTransportTest {
    @Test fun expiredTrainCannotAddAPendingMessage() {
        val chat = LocalChatTransport()
        val expired = ChatRoom("train:v2:old", ChatRoom.Kind.TRAIN, "L", null, 2, expiresAt = 1L)
        chat.send(expired, "test", "fixture")
        assertTrue(chat.messages.value.isEmpty())
    }

    @Test fun switchesRebindWithoutLeavingTheRoom() = runTest {
        val room = ChatRoom.station("2027-01-01", 101)
        val online = MutableStateFlow(false)
        val open = MutableStateFlow(true)
        val riding = MutableStateFlow(false)
        val seen = mutableListOf<Pair<ChatRoom?, Boolean>>()
        backgroundScope.launch { roomWatches(MutableStateFlow(room), open, riding, online).toList(seen) }
        testScheduler.runCurrent()
        online.value = true
        testScheduler.runCurrent()
        online.value = false
        testScheduler.runCurrent()
        open.value = false
        testScheduler.runCurrent()
        riding.value = true
        testScheduler.runCurrent()
        assertEquals(listOf(room to true, room to true, room to true, null to false, room to false), seen)
    }

    @Test
    fun messages_stay_pending_and_offline() {
        val chat = LocalChatTransport()
        assertFalse(chat.connected.value)
        val room = ChatRoom.station("1404-01-01", 101)
        chat.send(room, "سلام", "من", avatar = 2, rankTitle = "تازه‌وارد")
        val m = chat.messages.value.single()
        assertTrue(m.mine)
        assertTrue(m.pending)
        assertEquals("سلام", m.text)
        chat.clearRoom(room.id)
        assertTrue(chat.messages.value.isEmpty())
    }
}
