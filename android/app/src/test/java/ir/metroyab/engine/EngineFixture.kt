package ir.metroyab.engine

import ir.metroyab.model.CellObservation
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.MotionState
import ir.metroyab.model.Rat
import ir.metroyab.model.RadioSnapshot
import ir.metroyab.model.Route
import ir.metroyab.model.ServingKey
import ir.metroyab.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Line 1: A(1) - B(2) - C(3) - D(4) - E(5)
 * Line 2: X(10) - C(3) - Y(11)            (C is an interchange)
 * Cell 100+n is verified at station n.
 *
 * Shared by the engine's test classes: the little network, its cells and the scan helpers.
 */
abstract class EngineFixture {

    protected val network = MetroNetwork(
        lines = listOf(Line("l1", "1", "خط ۱", "Line 1", 0xFFFF0000), Line("l2", "2", "خط ۲", "Line 2", 0xFF0000FF)),
        stations = listOf(1, 2, 3, 4, 5, 10, 11).map { Station(it, "S$it", "S$it", null, null) },
        routes = listOf(
            Route("l1a", "l1", "", "", listOf(1, 2, 3, 4, 5)),
            Route("l1b", "l1", "", "", listOf(5, 4, 3, 2, 1)),
            Route("l2a", "l2", "", "", listOf(10, 3, 11)),
            Route("l2b", "l2", "", "", listOf(11, 3, 10)),
        ),
    )

    protected val knowledge = CellKnowledge(
        serving = listOf(1, 2, 3, 4, 5, 10, 11).associate {
            ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(StationLikelihood(it, 1.0))
        },
        neighbor = emptyMap(),
    )

    /** These fixtures have one cell per station: the first-station rule is tested on its own below. */
    protected val relaxed = EngineConfig(firstMinProbability = 0.6, firstConfirmScans = 2, firstMinWitnesses = 1, firstLonelyScore = 0)

    protected var clock = 1_000_000L

    protected fun cell(cid: Long, mnc: String = "11", slot: Int = 0) = CellObservation(
        slot = slot, mcc = "432", mnc = mnc, rat = Rat.LTE, registered = true, areaCode = 1,
        cid = cid, pci = 1, arfcn = 1850, rsrp = -90, rsrq = -10,
    )

    protected fun scan(engine: TrackingEngine, motion: MotionState, vararg cells: CellObservation): EngineUpdate {
        clock += 3_000
        // [motion] only documents the scenario: the engine reads standing/moving from the radio.
        return engine.onScan(RadioSnapshot(clock, emptyList(), cells.toList()))
    }

    /** Stand at a station for a few scans, then ride towards the next one. */
    protected fun visit(engine: TrackingEngine, station: Int): List<EngineEvent> {
        val events = mutableListOf<EngineEvent>()
        repeat(4) { events += scan(engine, MotionState.STILL, cell(100L + station)).events }
        repeat(10) { events += scan(engine, MotionState.MOVING).events }
        return events
    }
}
