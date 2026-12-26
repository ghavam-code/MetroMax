package ir.metromax.tracking

import ir.metromax.tracking.alarm.AlarmGeneration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmGenerationTest {
    @Test
    fun staleCallbackCannotReviveAStoppedAlarm() {
        val generation = AlarmGeneration()
        val ringing = generation.next()
        assertTrue(generation.isCurrent(ringing))
        generation.invalidate()
        assertFalse(generation.isCurrent(ringing))
        val next = generation.next()
        assertTrue(generation.isCurrent(next))
        assertFalse(generation.isCurrent(ringing))
    }
}
