package ir.metromax.data.reference

import org.junit.Assert.*
import org.junit.Test

class ReferenceGenerationTest {
    @Test fun previousMustMatchRoom() {
        assertTrue(ReferenceGeneration.compatible(ReferenceGeneration.SCHEMA))
        assertFalse(ReferenceGeneration.compatible(ReferenceGeneration.SCHEMA - 1))
        assertFalse(ReferenceGeneration.compatible(ReferenceGeneration.SCHEMA + 1))
    }

    @Test fun digestMatchesExportAndDetectsReplacements() {
        val a = CellStationEntity("432", "11", "LTE", 24760590L, 94, 1.0 / 29, 1, "tehran-3", null)
        val b = a.copy(stationId = 136, samples = 28, p = 28.0 / 29)
        val single = ReferenceGeneration.fingerprint(listOf(a))
        assertEquals("8809798541dd0439684f40206f0ef40c5a20f9e4c82a139204c62f239e8541db", single)
        val both = ReferenceGeneration.fingerprint(listOf(a, b))
        assertEquals(both, ReferenceGeneration.fingerprint(listOf(b, a)))
        assertNotEquals(single, both)
        assertNotEquals(single, ReferenceGeneration.fingerprint(listOf(a.copy(samples = 2))))
    }
}
