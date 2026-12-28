package ir.metromax.tracking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndergroundEvidenceTest {
    @Test fun ambiguousRadioCannotStartOrPermanentlyLatchTheHold() {
        val gate = UndergroundEvidence()
        repeat(4) { assertFalse(gate.update(true, null, 1.0, 1, 0)) }
        assertFalse(gate.update(true, 142, 0.3, 1, 0))
        assertFalse(gate.update(true, 142, 0.9, 1, 0))
        assertFalse(gate.update(true, 94, 0.9, 1, 0))
        assertTrue(gate.update(true, 94, 0.9, 1, 0))
        repeat(100) { assertTrue(gate.update(true, null, 0.0, 0, 0)) }
        assertTrue(gate.update(true, null, 0.0, 0, 1))
        assertFalse(gate.update(true, null, 0.0, 0, 1))
        repeat(2) { gate.update(true, 94, 0.9, 1, 0) }
        assertFalse(gate.update(false, 94, 0.9, 1, 0))
        assertFalse(gate.update(true, 94, 0.9, 1, 0))
    }
}
