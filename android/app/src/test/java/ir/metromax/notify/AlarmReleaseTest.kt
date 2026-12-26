package ir.metromax.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmReleaseTest {
    @Test
    fun laterStepsStillRunWhenAnEarlierCleanupFails() {
        val ran = mutableListOf<String>()
        var failed = 0
        AlarmRelease.run(
            { _: Exception -> failed++ },
            { ran += "vibrate" },
            { error("ringtone") },
            { ran += "speaker" },
            { ran += "volume" },
        )
        assertEquals(1, failed)
        assertEquals(listOf("vibrate", "speaker", "volume"), ran)
        assertTrue(ran.contains("vibrate"))
    }

    @Test
    fun secondStopIsSafe() {
        var stops = 0
        repeat(2) {
            AlarmRelease.run({}, { stops++ })
        }
        assertEquals(2, stops)
    }
}
