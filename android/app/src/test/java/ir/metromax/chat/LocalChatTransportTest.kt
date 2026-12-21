package ir.metromax.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalChatTransportTest {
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
