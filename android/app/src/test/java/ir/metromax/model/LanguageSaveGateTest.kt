package ir.metromax.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSaveGateTest {
    @Test
    fun secondBeginIsIgnoredUntilTheFirstEnds() {
        val gate = LanguageSaveGate()
        assertTrue(gate.tryBegin())
        assertTrue(gate.saving)
        assertFalse(gate.tryBegin())
        gate.end()
        assertFalse(gate.saving)
        assertTrue(gate.tryBegin())
    }
}
