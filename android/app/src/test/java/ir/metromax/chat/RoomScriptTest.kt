package ir.metromax.chat

import ir.metromax.chat.bots.RoomScript
import ir.metromax.chat.bots.RoomIntroductions
import org.junit.Assert.*
import org.junit.Test

class RoomScriptTest {
    @Test fun introductionsStopAfterFiveAndDoNotRewindWhenSwitchingRooms() {
        val visits = RoomIntroductions()
        val first = visits.forRoom("one")
        val next = first.delivered(0)!!
        assertEquals(RoomScript.next(4), next)
        val second = visits.forRoom("two")
        second.delivered(next)
        val resumed = visits.forRoom("one")
        repeat(4) { assertEquals(null, resumed.delivered(resumed.next!!)) }
        assertEquals(true, resumed.complete)
        resumed.delivered(5)
        assertEquals(5, resumed.count)
        assertEquals(1, second.count)
    }

    @Test fun serialTopicsAndQuietPeriod() {
        val script = RoomScript
        val lines = List(250) { "line$it" }
        val turns = script.turns(lines, script.speakers)
        assertEquals(250, turns.distinctBy { it.id }.size)
        assertTrue(turns.zipWithNext().none { it.first.speaker == it.second.speaker })
        assertTrue(turns[5].delayMs > turns[4].delayMs)
        assertEquals(List(4) { 5_000L }, turns.drop(1).take(4).map { it.delayMs })
        assertEquals(120000L, script.quietDelay(123L, 123L))
        assertEquals(0L, script.quietDelay(0L, 150000L))
        assertEquals(10, script.visibleCount(250))
        val partial = script.turns(lines, script.speakers, setOf("sara"))
        assertEquals(200, partial.size)
        assertTrue(partial.none { it.id.endsWith("/sara") })
        assertTrue(script.turns(lines, script.speakers, script.speakers.toSet()).isEmpty())
    }
}
