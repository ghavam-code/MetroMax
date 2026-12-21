package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerNotificationTest {
    @Test
    fun notifications_parse_from_array() {
        val rows = ServerNotification.parseList(
            """[{"id":9,"title":"هدیه","body":"۷ روز پرو","created_at":"2026-12-22T10:00:00Z"},
                {"id":10,"title":"","body":"خالی"}]"""
        )
        assertEquals(1, rows.size)
        assertEquals(9L, rows[0].id)
        assertEquals("notif_9", NotificationInbox.idOf(9))
    }
}
