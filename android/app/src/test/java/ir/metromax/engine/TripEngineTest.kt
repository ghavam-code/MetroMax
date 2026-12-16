package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.Rat
import ir.metromax.model.ServingKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A trip on the engine: alarms, the origin, leaving the route, the wrong platform, the overdue warning. Network: see [EngineFixture]. */
class TripEngineTest : EngineFixture() {

    @Test
    fun correctingThePrecedingStationUsesTimeSinceTheDistinctArrival() {
        fun sequence(backAfter: Long): Pair<List<TripEvent>, TripProgress?> {
            val tracker = TripTracker(network)
            tracker.start(Trip(5), 1)
            tracker.onArrived(2, 0)
            tracker.onArrived(3, 10_000)
            tracker.onArrived(3, 20_000)
            return tracker.onArrived(2, 10_000 + backAfter) to tracker.progress()
        }
        val (events, progress) = sequence(239_999)
        assertTrue(events.none { it is TripEvent.OffRoute })
        assertEquals(3, progress?.nextStationId)
        assertTrue(sequence(240_000).first.any { it is TripEvent.OffRoute })
    }

    @Test
    fun automaticOriginShowsPlatformUntilTheTrainAdvances() {
        val tracker = TripTracker(network)
        tracker.start(Trip(5), null)
        tracker.onArrived(2)
        assertEquals("l1a", tracker.progress()?.boardingRoute(network)?.id)
        tracker.onArrived(3)
        assertNull(tracker.progress()?.boardingRoute(network))
        tracker.start(Trip(1), 4)
        assertEquals(1, tracker.progress()?.boardingRoute(network)?.stopIds?.last())
    }

    @Test
    fun repeatedOriginNeverMeansTravelInReverse() {
        val tracker = TripTracker(network)
        tracker.start(Trip(5), 3)
        repeat(10) {
            assertTrue(tracker.onArrived(3, it * 60_000L).none { event -> event is TripEvent.OffRoute })
            assertEquals(4, tracker.progress()?.nextStationId)
        }
    }

    @Test
    fun aNewJourneyCannotInheritACorrection() {
        val tracker = TripTracker(network)
        tracker.start(Trip(5), 1)
        tracker.onArrived(2, 0)
        tracker.onArrived(3, 1_000)
        tracker.start(Trip(5), 3)
        assertTrue(tracker.onArrived(2, 2_000).any { it is TripEvent.OffRoute })
    }

    @Test
    fun selectedMapLinesPreserveTheSharedStationAndOnlyTheirOwnEdges() {
        val subset = network.forLines(setOf("l2"))
        assertEquals(setOf(3, 10, 11), subset.stationById.keys)
        assertEquals(listOf(10, 3, 11), subset.plan(10, 11)?.map { it.stationId })
        assertTrue(subset.routes.all { it.lineId == "l2" })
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
        assertEquals(
            5,
            events.filterIsInstance<EngineEvent.DestinationReached>().single().destinationId
        )
        // The pre-alarm comes before the destination alarm.
        assertTrue(events.indexOf(pre) < events.indexOfFirst { it is EngineEvent.DestinationReached })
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
            serving = mapOf(
                ServingKey("432", "11", Rat.LTE, 300L) to listOf(
                    StationLikelihood(
                        3,
                        1.0,
                        "l2"
                    )
                )
            ) +
                    listOf(1, 2, 4, 5, 10, 11).associate {
                        ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(
                            StationLikelihood(
                                it,
                                1.0
                            )
                        )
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
            serving = listOf("11", "35").associate {
                ServingKey("432", it, Rat.LTE, 203L) to listOf(
                    StationLikelihood(3, 1.0, "l1", "l1b")
                )
            },
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, sided, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 3))     // wants 3 -> 4 -> 5
        val events =
            (1..3).flatMap { scan(engine, MotionState.STILL, cell(203), cell(203, "35", 1)).events }
        val warning =
            events.filterIsInstance<EngineEvent.OffRoute>().single()   // once, not every scan
        assertTrue(!warning.boarded)
        assertTrue(warning.wrongDirection)
        assertEquals(4, warning.expectedNextId)
    }

    @Test
    fun withOneSimTheWrongPlatformNeedsSeveralScansInARow() {
        val sided = CellKnowledge(
            serving = mapOf(
                ServingKey("432", "11", Rat.LTE, 203L) to listOf(
                    StationLikelihood(
                        3,
                        1.0,
                        "l1",
                        "l1b"
                    )
                )
            ),
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(network, sided, relaxed)
        engine.startTrip(Trip(destinationId = 5, originId = 3))
        val early = (1..4).flatMap { scan(engine, MotionState.STILL, cell(203)).events }
        assertTrue(early.none { it is EngineEvent.OffRoute })
        val later = (1..6).flatMap { scan(engine, MotionState.STILL, cell(203)).events }
        assertTrue(later.filterIsInstance<EngineEvent.OffRoute>().single().wrongDirection)
    }

    @Test
    fun longOnUnknownCellsWithTheNextStationNotReachedIsSaidOnce() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 1)
        engine.startTrip(Trip(destinationId = 3))
        // Cell 999 names no station (the wrong-way station has no data for this operator).
        val events =
            (1..130).flatMap { scan(engine, MotionState.MOVING, cell(999)).events }   // 6.5 minutes
        val overdue = events.filterIsInstance<EngineEvent.Overdue>().single()
        assertEquals(1, overdue.fromStationId)
        assertEquals(2, overdue.expectedNextId)
    }

    @Test
    fun noOverdueWarningWhenThisOperatorIsUnknownAtTheNextStation() {
        val engine = TrackingEngine(network, knowledge, relaxed)
        visit(engine, 1)
        engine.startTrip(Trip(destinationId = 3))
        // A phone on operator 35 only: station 2 has no cell of that operator, so silence means nothing.
        val events = (1..130).flatMap { scan(engine, MotionState.MOVING, cell(999, "35")).events }
        assertTrue(events.none { it is EngineEvent.Overdue })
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
            serving = mapOf(
                ServingKey("432", "11", Rat.LTE, 203L) to listOf(
                    StationLikelihood(
                        3,
                        1.0,
                        "l1",
                        "l1b"
                    )
                )
            ) +
                    listOf(1, 2, 4, 5).associate {
                        ServingKey(
                            "432",
                            "11",
                            Rat.LTE,
                            100L + it
                        ) to listOf(StationLikelihood(it, 1.0))
                    },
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
    fun planUsesTheInterchange() {
        val plan = network.plan(1, 11)!!
        assertEquals(listOf(1, 2, 3, 11), plan.map { it.stationId })
        assertTrue(plan.single { it.stationId == 3 }.isTransfer)
        assertEquals(listOf(null, "l1", "l1", "l2"), plan.map { it.lineId })
    }
}
