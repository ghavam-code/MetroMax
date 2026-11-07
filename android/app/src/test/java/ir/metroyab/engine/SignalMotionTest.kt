package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.MotionState
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.Rat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SignalMotionTest {
    private var t = 0L

    private fun snap(vararg cells: Pair<Long, Int>) = RadioSnapshot(
        t.also { t += 5_000 }, emptyList(),
        cells.mapIndexed { slot, (cid, rsrp) ->
            CellObservation(slot, "432", "11", Rat.LTE, true, 1, cid, 1, 1850, rsrp, -10)
        },
    )

    @Test
    fun steadyCellsAreAStandingTrain() {
        val m = SignalMotion()
        repeat(5) { m.update(snap(100L to -85 + it % 3, 200L to -80)) }
        assertEquals(MotionState.STILL, m.state)
    }

    @Test
    fun aHandoverOrAFadingSignalIsARunningTrain() {
        val m = SignalMotion()
        repeat(5) { m.update(snap(100L to -85, 200L to -80)) }
        m.update(snap(101L to -90, 200L to -80))      // sector / station change
        assertEquals(MotionState.MOVING, m.state)

        val fade = SignalMotion()
        listOf(-80, -82, -85, -88, -93).forEach { fade.update(snap(100L to it)) }   // leaving the platform
        assertEquals(MotionState.MOVING, fade.state)
    }
}
