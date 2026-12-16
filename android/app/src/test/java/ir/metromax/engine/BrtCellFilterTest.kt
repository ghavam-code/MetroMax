package ir.metromax.engine

import ir.metromax.model.MotionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Street cells on a BRT ride must not place the metro engine outside the next metro leg. */
class BrtCellFilterTest : EngineFixture() {
    @Test
    fun emptyAllowListIgnoresEveryStreetCell() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        repeat(6) { scan(engine, MotionState.STILL, cell(101), cellStations = emptySet()) }
        assertNull(engine.currentEstimate().stationId)
    }

    @Test
    fun allowListStillPlacesTheNextMetroStop() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        repeat(6) { scan(engine, MotionState.STILL, cell(102), cellStations = setOf(2)) }
        assertEquals(2, engine.currentEstimate().stationId)
    }

    private fun scan(
        engine: TrackingEngine,
        motion: MotionState,
        cell: ir.metromax.model.CellObservation,
        cellStations: Set<Int>,
    ): EngineUpdate {
        clock += 3_000
        return engine.onScan(
            ir.metromax.model.RadioSnapshot(clock, emptyList(), listOf(cell)),
            cellStations = cellStations,
        )
    }
}
