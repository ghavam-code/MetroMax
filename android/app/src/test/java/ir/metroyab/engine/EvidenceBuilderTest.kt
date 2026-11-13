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

    @Test fun a_neighbour_match_counts_only_for_stations_the_person_can_be_at() {
        val neighbour = CellKnowledge(
            emptyMap(),
            mapOf(ir.metroyab.model.NeighborKey("432", "35", Rat.LTE, 1800, 310) to listOf(StationLikelihood(7, 1.0), StationLikelihood(8, 1.0))),
        )
        val scan = RadioSnapshot(0, emptyList(), listOf(CellObservation(1, "432", "35", Rat.LTE, false, null, null, 310, 1800, -90, -9)))
        val near = EvidenceBuilder.build(scan, neighbour, EngineConfig(), reachable = { it == 7 })
        assertTrue((near.scores[7] ?: 0.0) > 0.0)
        assertNull(near.scores[8])                                   // the same channel and id, tens of km away
        val all = EvidenceBuilder.build(scan, neighbour, EngineConfig())
        assertTrue((all.scores[8] ?: 0.0) > 0.0)                      // no limit: as before
    }
}
