package ir.metromax.ui.components.backgroundguide

import ir.metromax.ui.components.backgroundguide.GuidePhase.phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Covers phase boundaries so the finite guide holds each initial and final state without overshoot. */
class GuidePhaseTest {
    @Test
    fun clampsBeforeAndAfterTheInterval() {
        assertEquals(0f, phase(-100f, 1_000f, 3_000f), 0f)
        assertEquals(0f, phase(1_000f, 1_000f, 3_000f), 0f)
        assertEquals(1f, phase(3_000f, 1_000f, 3_000f), 0f)
        assertEquals(1f, phase(7_000f, 1_000f, 3_000f), 0f)
    }

    @Test
    fun interpolatesWithinTheInterval() {
        assertEquals(0.25f, phase(1_500f, 1_000f, 3_000f), 0f)
        assertEquals(0.5f, phase(2_000f, 1_000f, 3_000f), 0f)
        assertEquals(0.75f, phase(2_500f, 1_000f, 3_000f), 0f)
    }

    @Test
    fun keepsSequentialSwitchPhasesIndependent() {
        assertEquals(1f, phase(5_125f, 4_200f, 4_650f), 0f)
        assertEquals(0.5f, phase(5_125f, 4_900f, 5_350f), 0f)
        assertEquals(0f, phase(5_125f, 5_600f, 6_050f), 0f)
    }

    @Test
    fun replayRestoresInitialStateAndTheEndHoldsFinalState() {
        assertEquals(1f, phase(7_000f, 6_700f, 7_000f), 0f)
        assertEquals(1f, phase(8_000f, 6_700f, 7_000f), 0f)
        assertEquals(0f, phase(0f, 6_700f, 7_000f), 0f)
    }

    @Test
    fun rejectsEmptyOrReversedIntervals() {
        assertThrows(IllegalArgumentException::class.java) { phase(0f, 1f, 1f) }
        assertThrows(IllegalArgumentException::class.java) { phase(0f, 2f, 1f) }
    }
}
