package ir.metromax.tracking

import org.junit.Assert.*
import org.junit.Test

class RunTimingTest {
    @Test fun plannedWaitIsAllowedButStallSurvivesRecovery() {
        val run = RunTiming(100)
        run.sample(30100, 30000)
        assertFalse(run.delayed)
        run.sample(41100, 5000)
        run.sample(46100, 5000)
        assertTrue(run.delayed)
        assertEquals(30000L, run.longest)
        assertEquals(46000L, run.duration(46100))
        assertEquals(3, run.samples)
    }
}
