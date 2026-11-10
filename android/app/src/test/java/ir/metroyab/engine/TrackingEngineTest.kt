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
 */
class TrackingEngineTest {

    private val network = MetroNetwork(
        lines = listOf(Line("l1", "1", "خط ۱", "Line 1", 0xFFFF0000), Line("l2", "2", "خط ۲", "Line 2", 0xFF0000FF)),
        stations = listOf(1, 2, 3, 4, 5, 10, 11).map { Station(it, "S$it", "S$it", null, null) },
        routes = listOf(
            Route("l1a", "l1", "", "", listOf(1, 2, 3, 4, 5)),
            Route("l1b", "l1", "", "", listOf(5, 4, 3, 2, 1)),
            Route("l2a", "l2", "", "", listOf(10, 3, 11)),
            Route("l2b", "l2", "", "", listOf(11, 3, 10)),
        ),
    )

    private val knowledge = CellKnowledge(
        serving = listOf(1, 2, 3, 4, 5, 10, 11).associate {
            ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(StationLikelihood(it, 1.0))
        },
        neighbor = emptyMap(),
    )

    /** These fixtures have one cell per station: the first-station rule is tested on its own below. */
    private val relaxed = EngineConfig(firstMinProbability = 0.6, firstConfirmScans = 2, firstMinWitnesses = 1, firstLonelyScore = 0)

    private var clock = 1_000_000L

    private fun cell(cid: Long, mnc: String = "11", slot: Int = 0) = CellObservation(
        slot = slot, mcc = "432", mnc = mnc, rat = Rat.LTE, registered = true, areaCode = 1,
        cid = cid, pci = 1, arfcn = 1850, rsrp = -90, rsrq = -10,
    )

    private fun scan(engine: TrackingEngine, motion: MotionState, vararg cells: CellObservation): EngineUpdate {
        clock += 3_000
        // [motion] only documents the scenario: the engine reads standing/moving from the radio.
        return engine.onScan(RadioSnapshot(clock, emptyList(), cells.toList()))
    }

    /** Stand at a station for a few scans, then ride towards the next one. */
    private fun visit(engine: TrackingEngine, station: Int): List<EngineEvent> {
        val events = mutableListOf<EngineEvent>()
        repeat(4) { events += scan(engine, MotionState.STILL, cell(100L + station)).events }
        repeat(10) { events += scan(engine, MotionState.MOVING).events }
        return events
    }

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
    fun tripRaisesPreAlarmThenDestinationAlarm() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 1)
        engine.startTrip(Trip(destinationId = 5, alarmStopsBefore = 1))
        assertEquals(4, engine.currentEstimate().trip?.stopsLeft)

        val events = (2..5).flatMap { visit(engine, it) }
        val pre = events.filterIsInstance<EngineEvent.PreAlarm>().single()
        assertEquals(1, pre.stopsLeft)
        assertEquals(5, events.filterIsInstance<EngineEvent.DestinationReached>().single().destinationId)
        // The pre-alarm comes before the destination alarm.
        assertTrue(events.indexOf(pre) < events.indexOfFirst { it is EngineEvent.DestinationReached })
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
    fun theOriginPlansTheTripButIsNeverAnnouncedAsAnArrival() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        val events = engine.startTrip(Trip(destinationId = 5, alarmStopsBefore = 1, originId = 2))
        // Nothing is said and no position is claimed: the user may be far from the origin yet.
        assertTrue(events.isEmpty())
        assertNull(engine.currentEstimate().stationId)
        // ... but the plan is there from the first moment.
        assertEquals(3, engine.currentEstimate().trip?.stopsLeft)
    }

    @Test
    fun theCellsStillPlaceTheUserAtTheOriginWithTheUsualConfidence() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 2))
        val events = (1..4).flatMap { scan(engine, MotionState.STILL, cell(102)).events }
        assertEquals(2, events.filterIsInstance<EngineEvent.Arrived>().first().stationId)
        assertEquals(2, engine.currentEstimate().stationId)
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
            serving = mapOf(ServingKey("432", "11", Rat.LTE, 500L) to
                listOf(StationLikelihood(2, 0.5), StationLikelihood(3, 0.5))),
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, weak, relaxed)
        var asked: Int? = null
        repeat(8) { asked = scan(engine, MotionState.STILL, cell(500)).estimate.confirmStationId ?: asked }
        val question = asked ?: error("engine never asked")
        engine.rejectStation(question)
        val again = (1..3).map { scan(engine, MotionState.STILL, cell(500)).estimate.confirmStationId }
        assertTrue(question !in again)
    }

    @Test
    fun boardingTheWrongWayRaisesOffRoute() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 3))      // plan 3 -> 4 -> 5
        val events = visit(engine, 2)                                  // ...but the train went to 2
        val off = events.filterIsInstance<EngineEvent.OffRoute>().single()
        assertTrue(off.wrongDirection)
        assertEquals(4, off.expectedNextId)
        // Re-planned from where we are: 2 -> 3 -> 4 -> 5.
        assertEquals(3, engine.currentEstimate().trip?.stopsLeft)
    }

    @Test
    fun passedStationsDoNotCountAsStops() {
        val withWorks = MetroNetwork(network.lines, network.stations, network.routes.map {
            if (it.lineId == "l1") it.copy(passStationIds = setOf(4)) else it
        })
        val engine = TrackingEngine(withWorks, knowledge, relaxed)
        engine.startTrip(Trip(destinationId = 5, alarmStopsBefore = 1, originId = 3))
        // 3 -> (4, no stop) -> 5: one stop left, and that stop is the next one.
        val trip = engine.currentEstimate().trip!!
        assertEquals(1, trip.stopsLeft)
        assertEquals(5, trip.nextStationId)
    }

    @Test
    fun platformLineDecidesTheNextStationAtAnInterchange() {
        // Cell 300 is station 3's line-2 platform.
        val withPlatform = CellKnowledge(
            serving = mapOf(ServingKey("432", "11", Rat.LTE, 300L) to listOf(StationLikelihood(3, 1.0, "l2"))) +
                listOf(1, 2, 4, 5, 10, 11).associate {
                    ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(StationLikelihood(it, 1.0))
                },
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, withPlatform, relaxed)
        visit(engine, 10)                                    // on line 2 from X(10) ...
        repeat(4) { scan(engine, MotionState.STILL, cell(300)) }   // ... at C's line-2 platform
        assertEquals("l2", engine.currentEstimate().lineId)
        assertEquals(11, engine.currentEstimate().nextStationId)   // Y, not D of line 1
    }

    @Test
    fun wrongPlatformIsWarnedBeforeBoarding() {
        // Cell 203 = station 3's platform towards A (route l1b), heard by both SIMs.
        val sided = CellKnowledge(
            serving = listOf("11", "35").associate { ServingKey("432", it, Rat.LTE, 203L) to listOf(StationLikelihood(3, 1.0, "l1", "l1b")) },
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, sided, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 3))     // wants 3 -> 4 -> 5
        val events = (1..3).flatMap { scan(engine, MotionState.STILL, cell(203), cell(203, "35", 1)).events }
        val warning = events.filterIsInstance<EngineEvent.OffRoute>().single()   // once, not every scan
        assertTrue(warning.wrongDirection)
        assertEquals(4, warning.expectedNextId)
    }

    @Test
    fun aStaleOriginDoesNotThrowAConfidentPositionBack() {
        // Ahang, Nov 2026: the cells said Ahang for minutes; restarting the trip with the
        // origin still set to the first station must not move the user back there.
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 3)
        repeat(4) { scan(engine, MotionState.STILL, cell(103)) }
        val events = engine.startTrip(Trip(destinationId = 5, originId = 1))
        assertTrue(events.none { it is EngineEvent.Arrived })
        assertEquals(3, engine.currentEstimate().stationId)
        assertEquals(2, engine.currentEstimate().trip?.stopsLeft)
    }

    @Test
    fun noWrongPlatformWarningWhileRidingTheRightWay() {
        // Molavi, Nov 2026: a cell wrongly tagged with the opposite direction, heard on a
        // train that had just come from the previous station of the planned direction.
        val sided = CellKnowledge(
            serving = mapOf(ServingKey("432", "11", Rat.LTE, 203L) to listOf(StationLikelihood(3, 1.0, "l1", "l1b"))) +
                listOf(1, 2, 4, 5).associate { ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(StationLikelihood(it, 1.0)) },
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, sided, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 1))
        visit(engine, 2)
        val events = (1..4).flatMap { scan(engine, MotionState.STILL, cell(203)).events }
        assertEquals(3, engine.currentEstimate().stationId)
        assertTrue(events.none { it is EngineEvent.OffRoute })
    }

    @Test
    fun transferGuideNamesLineAndPlatform() {
        val plan = network.plan(1, 11)!!
        val t = TransferGuide.next(network, plan)!!
        assertEquals(3, t.stationId)
        assertEquals("l1", t.fromLineId)
        assertEquals("l2", t.toLineId)
        assertEquals("l2a", t.routeId)
        assertEquals(11, t.towardsStationId)   // the platform is signed with the terminus
        assertEquals(11, t.nextStopId)
        assertNull(TransferGuide.next(network, network.plan(1, 5)!!))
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
            serving = listOf(1, 2, 3, 4, 5).associate { ServingKey("432", "11", Rat.LTE, it * 256L + 11) to listOf(StationLikelihood(it, 1.0)) },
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
    fun planUsesTheInterchange() {
        val plan = network.plan(1, 11)!!
        assertEquals(listOf(1, 2, 3, 11), plan.map { it.stationId })
        assertTrue(plan.single { it.stationId == 3 }.isTransfer)
        assertEquals(listOf(null, "l1", "l1", "l2"), plan.map { it.lineId })
    }

    @Test
    fun searchIgnoresArabicLettersAndSpaces() {
        val net = MetroNetwork(emptyList(), listOf(Station(1, "شهید بهشتی", "Shahid Beheshti", null, null)), emptyList())
        assertEquals(1, net.search("شهيد بهشتي").single().id)
        assertEquals(1, net.search("beheshti").single().id)
    }

    /** Same mapping, also known for a second operator. */
    private fun CellKnowledge.withOperator(mnc: String): CellKnowledge {
        val serving = listOf(1, 2, 3, 4, 5, 10, 11).flatMap { st ->
            listOf("11", mnc).map { ServingKey("432", it, Rat.LTE, 100L + st) to listOf(StationLikelihood(st, 1.0)) }
        }.toMap()
        return CellKnowledge(serving, emptyMap())
    }

    // ---- the first station of a tracking must be right: two different cells, or a long steady lead

    private fun firstStation(engine: TrackingEngine, scans: Int, vararg cells: CellObservation): Int? {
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
