package ir.metromax.engine

import ir.metromax.model.MotionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies a GPS gap can hold only the same stationary platform, with a bounded lifetime. */
class SurfaceStopHoldTest {
    @Test
    fun staleFixHoldsUntilItExpiresOrMovementResumes() {
        val hold = SurfaceStopHold()
        assertFalse(hold.update(1, MotionState.STILL, 100_000, 99_000, true))
        assertTrue(hold.update(1, MotionState.STILL, 110_000, null, false))
        assertFalse(hold.update(2, MotionState.STILL, 111_000, null, false))
        assertFalse(hold.update(1, MotionState.MOVING, 112_000, null, false))
        assertFalse(hold.update(1, MotionState.STILL, 113_000, null, false))
        hold.update(1, MotionState.STILL, 120_000, 119_000, true)
        assertTrue(hold.update(1, MotionState.STILL, 193_000, null, false))
        assertFalse(hold.update(1, MotionState.STILL, 210_000, null, false))
    }

    @Test
    fun freshFixAwayFromTheStationRevokesTheHold() {
        val hold = SurfaceStopHold()
        hold.update(1, MotionState.STILL, 100_000, 99_000, true)
        assertFalse(hold.update(1, MotionState.STILL, 105_000, 104_000, false))
        assertFalse(hold.update(1, MotionState.STILL, 115_000, null, false))
    }
}
