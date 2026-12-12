package ir.metromax.engine

import ir.metromax.model.MotionState
import ir.metromax.model.Rat
import ir.metromax.model.ServingKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two sectors cover both adjacent platforms. The second SIM is almost evenly split. */
class SharedCellTest : EngineFixture() {
    private val shared = CellKnowledge(
        mapOf(
            ServingKey("432", "11", Rat.LTE, 201L) to listOf(StationLikelihood(2, 0.17), StationLikelihood(3, 0.83)),
            ServingKey("432", "11", Rat.LTE, 202L) to listOf(StationLikelihood(2, 0.49), StationLikelihood(3, 0.51)),
            ServingKey("432", "11", Rat.LTE, 203L) to listOf(StationLikelihood(3, 1.0)),
            ServingKey("432", "11", Rat.LTE, 204L) to listOf(StationLikelihood(2, 1.0)),
        ), emptyMap(),
    )

    @Test fun weakOverlapDoesNotAnnounceTheNextStopAndBounceBack() {
        val engine = TrackingEngine(network, shared)
        engine.confirmStation(2)
        repeat(10) {
            val result = scan(engine, MotionState.STILL, cell(201).copy(rsrp = -98), cell(202, slot = 1))
            assertEquals(2, result.estimate.stationId)
        }
        repeat(3) {
            val result = scan(engine, MotionState.STILL, cell(201).copy(rsrp = -98), cell(204, slot = 1))
            assertEquals(2, result.estimate.stationId)
        }
        repeat(4) { assertEquals(2, scan(engine, MotionState.STILL, cell(204)).estimate.stationId) }
        repeat(5) { scan(engine, MotionState.MOVING, cell(201).copy(rsrp = -75), cell(202, slot = 1)) }
        assertEquals(3, engine.currentEstimate().stationId)
    }

    @Test fun independentWeakCellStillConfirmsTheArrival() {
        val engine = TrackingEngine(network, shared)
        engine.confirmStation(2)
        repeat(5) { scan(engine, MotionState.MOVING, cell(202), cell(203, slot = 1)) }
        assertEquals(3, engine.currentEstimate().stationId)
    }

    @Test fun clearlyDominantSectorAloneKeepsNormalConfirmation() {
        val engine = TrackingEngine(network, shared)
        engine.confirmStation(2)
        repeat(6) { scan(engine, MotionState.MOVING, cell(201)) }
        assertEquals(3, engine.currentEstimate().stationId)
    }

    @Test fun persistentOverlapDoesNotPermanentlyLockThePreviousStation() {
        val engine = TrackingEngine(network, shared)
        engine.confirmStation(2)
        repeat(30) { scan(engine, MotionState.MOVING, cell(201), cell(202, slot = 1)) }
        assertEquals(3, engine.currentEstimate().stationId)
    }
}
