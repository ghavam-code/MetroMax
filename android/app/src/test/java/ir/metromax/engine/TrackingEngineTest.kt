package ir.metromax.engine

import ir.metromax.model.CellObservation
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.Rat
import ir.metromax.model.ServingKey
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the person is: arrivals, the first station, confirmations, unknown cells. Network: see [EngineFixture]. */
class TrackingEngineTest : EngineFixture() {

    @Test
    fun arrivesAtKnownStationsAndGuessesDirection() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        val first = visit(engine, 1)
        assertEquals(listOf(1), first.filterIsInstance<EngineEvent.Arrived>().map { it.stationId })

        val second = visit(engine, 2)
        val arrived = second.filterIsInstance<EngineEvent.Arrived>().single()
        assertEquals(2, arrived.stationId)
        // Travelling 1 -> 2, so the next stop is 3.
        assertEquals(3, arrived.nextStationId)
        assertEquals(1, engine.currentEstimate().previousStationId)
    }

    @Test
    fun unknownCellsNeverAnnounceAStation() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        val events = (1..20).flatMap { scan(engine, MotionState.STILL, cell(999)).events }
        assertTrue(events.isEmpty())
        assertNull(engine.currentEstimate().stationId)
    }

    @Test
    fun confirmationPinsTheStationImmediately() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        val events = engine.confirmStation(4)
        assertEquals(4, (events.single() as EngineEvent.Arrived).stationId)
        assertEquals(4, engine.currentEstimate().stationId)
    }

    @Test
    fun twoSimsAgreeingArriveFaster() {
        val single = TrackingEngine(network, knowledge, relaxed)
        val dual = TrackingEngine(network, knowledge.withOperator("35"), relaxed)
        val oneSim = scan(single, MotionState.MOVING, cell(103))
        clock -= 3_000
        val twoSims = scan(dual, MotionState.MOVING, cell(103), cell(103, mnc = "35", slot = 1))
        assertTrue(twoSims.estimate.candidates[0].probability > oneSim.estimate.candidates[0].probability)
    }

    @Test
    fun anUnsureScanBreaksTheArrivalStreak() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        // One confident MOVING scan (score 1 of 2) ...
        assertTrue(scan(engine, MotionState.MOVING, cell(103)).events.isEmpty())
        // ... then a long gap without evidence: the next single scan must not "arrive" yet.
        repeat(30) { scan(engine, MotionState.MOVING) }
        assertTrue(scan(engine, MotionState.MOVING, cell(103)).events.isEmpty())
    }

    @Test
    fun answeringNoStopsTheQuestionUntilTheTrainMoves() {
        val weak = CellKnowledge(
            serving = mapOf(
                ServingKey("432", "11", Rat.LTE, 500L) to
                        listOf(StationLikelihood(2, 0.5), StationLikelihood(3, 0.5))
            ),
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, weak, relaxed)
        var asked: Int? = null
        repeat(8) {
            asked = scan(engine, MotionState.STILL, cell(500)).estimate.confirmStationId ?: asked
        }
        val question = asked ?: error("engine never asked")
        engine.rejectStation(question)
        val again =
            (1..3).map { scan(engine, MotionState.STILL, cell(500)).estimate.confirmStationId }
        assertTrue(question !in again)
    }

    @Test
    fun arrivalTimeIsKeptForTheMap() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 1)
        val at = engine.currentEstimate().arrivedAtMillis
        assertTrue(at > 0)
        repeat(3) { scan(engine, MotionState.MOVING, cell(101)) }
        assertEquals(at, engine.currentEstimate().arrivedAtMillis)
    }

    @Test
    fun anUnknownSectorOfAKnownBaseStationStillNamesTheStation() {
        // Cells 101..: eNB = cid / 256. Station 3's known cell is 3 * 256 + 11; the phone
        // moves to sector 13 of the same eNB (a transfer corridor) - still station 3.
        val k = CellKnowledge(
            serving = listOf(1, 2, 3, 4, 5).associate {
                ServingKey(
                    "432",
                    "11",
                    Rat.LTE,
                    it * 256L + 11
                ) to listOf(StationLikelihood(it, 1.0))
            },
            neighbor = emptyMap(),
        )
        assertEquals(3, k.forBaseStation(ServingKey("432", "11", Rat.LTE, 3 * 256L + 13)))
        assertNull(k.forBaseStation(ServingKey("432", "11", Rat.LTE, 9 * 256L + 13)))
        val engine = TrackingEngine(network, k, relaxed)
        repeat(4) { scan(engine, MotionState.STILL, cell(3 * 256L + 11)) }
        repeat(20) { scan(engine, MotionState.STILL, cell(3 * 256L + 13)) }
        assertEquals(3, engine.currentEstimate().stationId)
        assertTrue(engine.currentEstimate().probability > 0.9)
    }

    @Test
    fun searchIgnoresArabicLettersAndSpaces() {
        val net = MetroNetwork(
            emptyList(),
            listOf(Station(1, "شهید بهشتی", "Shahid Beheshti", null, null)),
            emptyList()
        )
        assertEquals(1, net.search("شهيد بهشتي").single().id)
        assertEquals(1, net.search("beheshti").single().id)
    }

    /** Same mapping, also known for a second operator. */
    private fun CellKnowledge.withOperator(mnc: String): CellKnowledge {
        val serving = listOf(1, 2, 3, 4, 5, 10, 11).flatMap { st ->
            listOf("11", mnc).map {
                ServingKey("432", it, Rat.LTE, 100L + st) to listOf(
                    StationLikelihood(st, 1.0)
                )
            }
        }.toMap()
        return CellKnowledge(serving, emptyMap())
    }

    // ---- the first station of a tracking must be right: two different cells, or a long steady lead

    private fun firstStation(
        engine: TrackingEngine,
        scans: Int,
        vararg cells: CellObservation
    ): Int? {
        repeat(scans) { scan(engine, MotionState.STILL, *cells) }
        return engine.currentEstimate().stationId
    }

    @Test
    fun theFirstStationNeedsTwoDifferentCellsNamingIt() {
        val dual = TrackingEngine(network, knowledge.withOperator("35"))
        // Two cells (the two SIMs) both say station 2: announced after a few scans.
        assertEquals(2, firstStation(dual, 4, cell(102), cell(102, mnc = "35", slot = 1)))
    }

    @Test
    fun aSingleCellDoesNotPlaceTheFirstStationQuickly() {
        val engine = TrackingEngine(network, knowledge)
        assertNull(firstStation(engine, 6, cell(102)))          // ~18 s on one cell: still waiting
        // A long steady lead (about 12 steady scans) is enough when only one SIM hears the metro.
        assertEquals(2, firstStation(engine, 10, cell(102)))
    }

    @Test
    fun twoCellsThatDisagreeNeverPlaceTheFirstStation() {
        val dual = TrackingEngine(network, knowledge.withOperator("35"))
        // One SIM hears station 2's cell, the other station 3's: no witness is stronger than the other.
        assertNull(firstStation(dual, 8, cell(102), cell(103, mnc = "35", slot = 1)))
    }

    @Test
    fun laterStationsStillNeedOnlyOneCell() {
        val engine = TrackingEngine(network, knowledge.withOperator("35"))
        firstStation(engine, 4, cell(101), cell(101, mnc = "35", slot = 1))
        repeat(10) { scan(engine, MotionState.MOVING) }
        val events = (1..4).flatMap { scan(engine, MotionState.STILL, cell(102)).events }
        assertEquals(listOf(2), events.filterIsInstance<EngineEvent.Arrived>().map { it.stationId })
    }
}
