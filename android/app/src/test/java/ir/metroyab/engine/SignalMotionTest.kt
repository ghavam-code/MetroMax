package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.MotionState
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.Rat
import ir.metroyab.sensors.StepFinder
import ir.metroyab.sensors.StepWindow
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

    @Test
    fun walkingRhythmIsFoundInTheAccelerometer() {
        val finder = StepFinder()
        val window = StepWindow()
        var walking = false
        // 1.8 steps/s, 50 Hz samples, bumps of 3 m/s^2 on top of gravity.
        for (i in 0 until 50 * 8) {
            val time = i * 20L
            val g = 9.81f + 3f * sin(2 * PI * 1.8 * time / 1000.0).toFloat().coerceAtLeast(0f)
            if (finder.add(time, g)) window.add(time)
            walking = window.isWalking(time)
        }
        assertTrue(walking)
        assertTrue(window.cadence(8_000) in 95..120)
    }

    @Test
    fun aTrainsRattleIsNotWalking() {
        val window = StepWindow()
        // Irregular bumps: 0.3, 0.9, 0.35, 0.8 ... seconds apart.
        var time = 0L
        listOf(300, 900, 350, 800, 320, 950, 330, 870).forEach { time += it; window.add(time) }
        assertFalse(window.isWalking(time))
    }
}
