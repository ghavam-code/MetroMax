package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.Rat
import ir.metroyab.model.ServingKey
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What one scan says about the stations: here, sectors never seen before of a known base station. */
class EvidenceBuilderTest {
    // --- the wrong-way hop of 11 Nov 2026: an unknown sector of Mohammadiyeh's own base station

    private val known = CellKnowledge(
        mapOf(ServingKey("432", "35", Rat.LTE, 43727372) to listOf(StationLikelihood(68, 1.0))), emptyMap(),
    )
    private fun scan(cid: Long, rsrp: Int) = RadioSnapshot(0, emptyList(), listOf(
        CellObservation(1, "432", "35", Rat.LTE, true, 62804, cid, 310, 1800, rsrp, -8),
    ))

    @Test fun a_strong_new_sector_of_another_stations_base_station_names_that_station() {
        val e = EvidenceBuilder.build(scan(43727431, -73), known, EngineConfig(), expectedNext = 136, current = 94)
        assertTrue((e.scores[68] ?: 0.0) > 0.0)
    }

    @Test fun a_weak_one_does_not_since_it_also_covers_the_approach_tunnel() {
        val e = EvidenceBuilder.build(scan(43727433, -96), known, EngineConfig(), expectedNext = 136, current = 94)
        assertNull(e.scores[68])
        // ... unless it is the station we are at (transfer corridors)
        assertTrue((EvidenceBuilder.build(scan(43727433, -96), known, EngineConfig(), current = 68).scores[68] ?: 0.0) > 0.0)
    }
}
