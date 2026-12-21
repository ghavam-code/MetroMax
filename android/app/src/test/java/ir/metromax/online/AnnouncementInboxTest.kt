package ir.metromax.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementInboxTest {
    @Test
    fun announcements_parse_from_a_json_array() {
        val rows = ServerAnnouncement.parseList(
            """[{"id":7,"title":"به‌روزرسانی","body":"نسخه تازه آماده است","starts_at":"2026-12-22T10:00:00Z"},
                {"id":8,"title":"","body":"خالی"}]"""
        )
        assertEquals(1, rows.size)
        assertEquals(7L, rows[0].id)
        assertEquals("به‌روزرسانی", rows[0].title)
        assertEquals("announcement_7", AnnouncementInbox.idOf(7))
    }

    @Test
    fun a_wrapper_object_is_also_accepted() {
        val rows = ServerAnnouncement.parseList("""{"announcements":[{"id":1,"title":"الف","body":"ب"}]}""")
        assertEquals(1, rows.size)
        assertTrue(rows[0].at > 0)
    }
}
