package ir.metromax.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCapTest {
    private fun msg(room: String, n: Int) =
        ChatMessage(room, "m$n", n.toLong(), mine = false, sender = "x", pending = false)

    @Test
    fun a_room_keeps_only_its_99_newest() {
        val list = (1..150).map { msg("a", it) }
        val kept = capPerRoom(list)
        assertEquals(99, kept.size)
        assertEquals("m52", kept.first().text)
        assertEquals("m150", kept.last().text)
    }

    @Test
    fun rooms_are_capped_separately_and_keep_their_order() {
        val list = (1..120).map { msg("a", it) } + (1..30).map { msg("b", 1000 + it) }
        val kept = capPerRoom(list)
        assertEquals(99, kept.count { it.roomId == "a" })
        assertEquals(30, kept.count { it.roomId == "b" })
        assertTrue(
            kept.map { it.sentAt }.zipWithNext()
                .all { (x, y) -> x < y || kept.first { it.sentAt == x }.roomId != kept.first { it.sentAt == y }.roomId || x < y })
    }

    @Test
    fun clearing_a_room_or_everything() {
        // Server switched off: everything stays on the phone.
        val t =
            ir.metromax.online.ServerChatTransport(
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
                canRead = { false }, canSend = { false }, token = { null }, cityId = { "tehran" })
        val a = ChatRoom.station("d", 1)
        val b = ChatRoom.station("d", 2)
        repeat(120) { t.send(a, "x$it", "me") }
        t.send(b, "hi", "me")
        assertEquals(99, t.messages.value.count { it.roomId == a.id })
        t.clearRoom(a.id)
        assertEquals(listOf(b.id), t.messages.value.map { it.roomId })
        t.clearAll()
        assertTrue(t.messages.value.isEmpty())
    }
}
