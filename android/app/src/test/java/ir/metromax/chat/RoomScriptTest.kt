package ir.metromax.chat

import ir.metromax.chat.bots.RoomScript
import org.junit.Assert.*
import org.junit.Test

class RoomScriptTest {
    @Test fun serialTopicsAndQuietPeriod() {
        val script = RoomScript
        val lines = List(250) { "line$it" }
        val turns = script.turns(lines, script.speakers)
        assertEquals(250, turns.distinctBy { it.id }.size)
        assertTrue(turns.zipWithNext().none { it.first.speaker == it.second.speaker })
        assertTrue(turns[5].delayMs > turns[4].delayMs)
        assertEquals(120000L, script.quietDelay(123L, 123L))
        assertEquals(0L, script.quietDelay(0L, 150000L))
        assertEquals(10, script.visibleCount(250))
        val partial = script.turns(lines, script.speakers, setOf("sara"))
        assertEquals(200, partial.size)
        assertTrue(partial.none { it.id.endsWith("/sara") })
        assertTrue(script.turns(lines, script.speakers, script.speakers.toSet()).isEmpty())
    }
}
