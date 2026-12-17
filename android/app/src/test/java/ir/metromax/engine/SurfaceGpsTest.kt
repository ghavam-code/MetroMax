package ir.metromax.engine

import ir.metromax.model.CellObservation
import ir.metromax.model.GpsFix
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.MotionState
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.model.Route
import ir.metromax.model.ServingKey
import ir.metromax.model.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceGpsTest {
    // 1 and 2 on the ground about 1.5 km apart, 3 underground; line B stops at 2 underground (an Eram-e Sabz).
    private val net = MetroNetwork(
        listOf(Line("A", "A", "A", "A", 0), Line("B", "B", "B", "B", 0)),
        listOf(
            Station(1, "یک", "", 35.0000, 51.0, surface = true),
            Station(2, "دو", "", 35.0135, 51.0, surface = true),
            Station(3, "سه", "", 35.0270, 51.0, surface = false),
            Station(4, "چهار", "", 35.0135, 51.02, surface = false),
        ),
        listOf(
            Route("A:n", "A", "", "", listOf(1, 2, 3), surfaceStationIds = setOf(1, 2)),
            Route("B:e", "B", "", "", listOf(2, 4), surfaceStationIds = emptySet()),
        ),
    )
    private val config = EngineConfig()
    private val gps = SurfaceGps(net, config)
    private val now = 100_000L
    private fun fixAt(lat: Double, acc: Float = 10f) = GpsFix(now - 1_000, lat, 51.0, acc)

    @Test
    fun atThePlatformTheGpsHas60PercentAndTheCellsTheRest() {
        val v = gps.view(fixAt(35.0135), now, "A")!!
        assertEquals(0.6, v.share, 1e-9)
        assertEquals(1.0, v.at.getValue(2), 1e-9)
        // Cells all on 1: 2 gets the GPS's 60 %, 1 keeps the cells' 40 %.
        assertEquals(0.6, v.mix(2, 0.0), 1e-9)
        assertEquals(0.4, v.mix(1, 1.0), 1e-9)
    }

    @Test
    fun theShareFallsTo40PercentAtTheEdgeAndTheOpinionFadesFaster() {
        val at500 = gps.view(fixAt(35.0135 - 499 / 111_000.0), now, "A")!!
        assertEquals(0.4, at500.share, 0.01)
        val at300 = gps.view(fixAt(35.0135 - 300 / 111_000.0), now, "A")!!
        assertTrue(at300.share in 0.45..0.55)
        // 300 m out the GPS is far from saying "at the platform": with the cells on 1 the mix stays well under 60 %.
        assertTrue(at300.mix(2, 0.0) < 0.3)
        assertNull(gps.view(fixAt(35.0135 - 600 / 111_000.0), now, "A"))
    }

    @Test
    fun undergroundThereIsNoShare() {
        assertNull(gps.view(fixAt(35.0270), now, "A"))
        // Line B's platform at 2 is underground: the fix above it gives nothing.
        assertNull(gps.view(fixAt(35.0135), now, "B"))
    }

    @Test
    fun roughOrOldFixesAreIgnored() {
        assertNull(gps.view(fixAt(35.0135, acc = 120f), now, "A"))
        assertNull(gps.view(GpsFix(now - 60_000, 35.0135, 51.0, 10f), now, "A"))
        assertNull(gps.view(null, now, "A"))
    }

    // ---------------------------------------------------------------- end to end (the engine itself)
    private val knowledge = CellKnowledge(
        serving = listOf(1, 2, 3).associate {
            ServingKey("432", "11", Rat.LTE, 100L + it) to listOf(
                StationLikelihood(it, 1.0)
            )
        },
        neighbor = emptyMap(),
    )
    private val relaxed = EngineConfig(
        firstMinProbability = 0.6,
        firstConfirmScans = 2,
        firstMinWitnesses = 1,
        firstLonelyScore = 0
    )
    private var clock = 1_000_000L

    private fun cell(cid: Long) = CellObservation(
        slot = 0, mcc = "432", mnc = "11", rat = Rat.LTE, registered = true, areaCode = 1,
        cid = cid, pci = 1, arfcn = 1850, rsrp = -90, rsrq = -10
    )

    private fun scan(engine: TrackingEngine, cid: Long, fixLat: Double?): EngineUpdate {
        clock += 3_000
        val fix = fixLat?.let { GpsFix(clock - 500, it, 51.0, 10f) }
        return engine.onScan(RadioSnapshot(clock, emptyList(), listOf(cell(cid))), surfaceFix = fix)
    }

    /** At station 1 by its cell; then [scans] more scans still on 1's cell with the fix at [fixLat]: where does it end? */
    private fun stuckOnOne(fixLat: Double?, scans: Int = 12): Int? {
        val engine = TrackingEngine(net, knowledge, relaxed)
        repeat(6) { scan(engine, 101, null) }
        assertEquals(1, engine.currentEstimate().stationId)
        repeat(scans) { scan(engine, 101, fixLat) }
        return engine.currentEstimate().stationId
    }

    @Test
    fun plannedSurfaceStopCanRecoverAfterGpsSilenceWithoutCells() {
        val engine = TrackingEngine(net, knowledge, config)
        engine.startTrip(Trip(3, originId = 1))
        fun observe(at: Long, metres: Double, accuracy: Float): EngineUpdate {
            val fix = GpsFix(at, 35.0135 - metres / 110_540.0, 51.0, accuracy)
            return engine.onScan(RadioSnapshot(at, emptyList(), emptyList()), surfaceFix = fix)
        }
        observe(100_000, 55.0, 14f)
        observe(114_000, 36.0, 17f)
        observe(118_000, 30.0, 38f)
        val silent = engine.onScan(RadioSnapshot(170_000, emptyList(), emptyList()))
        assertTrue(silent.events.none { it is EngineEvent.Arrived })
        val resumed = observe(198_000, 45.0, 30f)
        assertEquals(2, resumed.estimate.stationId)
        assertEquals(1, resumed.events.count { it is EngineEvent.Arrived && !it.byUser })
        assertTrue(observe(205_000, 61.0, 13f).events.none { it is EngineEvent.Arrived })
    }

    @Test
    fun approachingAPlatformChangesOnlyTheSilentScore() {
        val engine = TrackingEngine(net, knowledge, relaxed)
        repeat(6) { scan(engine, 101, null) }
        engine.startTrip(Trip(3, originId = 1))

        val at470 = scan(engine, 101, 35.0135 - 470 / 111_000.0)
        assertEquals(Candidate(2, 0.70), at470.estimate.surfaceApproach)
        assertEquals(1, at470.estimate.stationId)
        assertTrue(at470.events.isEmpty())

        repeat(4) {
            val at300 = scan(engine, 101, 35.0135 - 300 / 111_000.0)
            assertEquals(Candidate(2, 0.85), at300.estimate.surfaceApproach)
            assertEquals(1, at300.estimate.stationId)
            assertTrue(at300.events.isEmpty())
        }
        val atPlatform = scan(engine, 101, 35.0135)
        assertEquals(2, atPlatform.estimate.stationId)
        assertEquals(1.0, atPlatform.estimate.probability, 0.0)
        assertEquals(
            2,
            atPlatform.events.filterIsInstance<EngineEvent.Arrived>().single().stationId
        )
    }

    @Test
    fun theTrainStandingAtTheNextGroundStationIsAnnouncedAlthoughTheCellsAreStuck() {
        assertEquals(2, stuckOnOne(35.0135))
    }

    @Test
    fun withoutTheGpsTheCellsKeepThePreviousStation() {
        assertEquals(1, stuckOnOne(null))
    }

    @Test
    fun aTrainHeldAtASignal300mOutIsNotThereYet() {
        assertEquals(1, stuckOnOne(35.0135 - 300 / 111_000.0))
    }

    @Test
    fun undergroundTheFixChangesNothing() {
        // The fix above underground station 3 (as if a stale one): still 1.
        assertEquals(1, stuckOnOne(35.0270))
    }

    @Test
    fun afterTheGpsPlacedTheUserTheCellsStaleStationIsNotAnnouncedBackwards() {
        val engine = TrackingEngine(net, knowledge, relaxed)
        repeat(6) { scan(engine, 101, null) }
        repeat(8) { scan(engine, 101, 35.0135) }
        assertEquals(2, engine.currentEstimate().stationId)
        // Two more scans the cells still say 1, the fix is gone (doors closing, receiver lost the sky).
        repeat(2) { scan(engine, 101, null) }
        assertEquals(2, engine.currentEstimate().stationId)
        // Then the cells catch up with 2.
        repeat(4) { scan(engine, 102, null) }
        assertEquals(2, engine.currentEstimate().stationId)
    }

    @Test
    fun standingOnAPlatformTheGpsConfirmsPlacesAStationNoKnownCellNames() {
        // A city without cells (or a cell not learnt): at 2 by the GPS on a trip towards 3, then the train stands at 1
        // (the wrong way, off the plan) on an unknown cell. The confirmed platform is enough on its own.
        val engine = TrackingEngine(net, knowledge, relaxed)
        repeat(6) { scan(engine, 101, null) }
        repeat(8) { scan(engine, 102, 35.0135) }
        assertEquals(2, engine.currentEstimate().stationId)
        engine.startTrip(Trip(3, originId = 2))
        repeat(12) { scan(engine, 999, 35.0000) }
        assertEquals(1, engine.currentEstimate().stationId)
    }

    @Test
    fun aHeldPlatformTakesNoChangeWhileTheTrainStands() {
        // Standing at 2 on one cell that also reaches 3 (and leans to 3); the GPS holds the platform. The fix then goes
        // for a short while, the train still standing on the same cell: 3 is not announced.
        val shared = CellKnowledge(
            serving = listOf(1, 2, 3).associate {
                ServingKey(
                    "432",
                    "11",
                    Rat.LTE,
                    100L + it
                ) to listOf(StationLikelihood(it, 1.0))
            } +
                    (ServingKey("432", "11", Rat.LTE, 105L) to listOf(
                        StationLikelihood(2, 0.3),
                        StationLikelihood(3, 0.7)
                    )),
            neighbor = emptyMap(),
        )
        val engine = TrackingEngine(net, shared, relaxed)
        repeat(6) { scan(engine, 102, null) }
        engine.startTrip(Trip(3, originId = 2))
        repeat(12) { scan(engine, 105, 35.0135) }
        assertEquals(MotionState.STILL, engine.currentEstimate().motion)
        assertEquals(2, engine.currentEstimate().stationId)
        val held = (1..6).map { scan(engine, 105, null) }
        assertTrue(held.all { it.estimate.motion == MotionState.STILL })
        assertEquals(2, engine.currentEstimate().stationId)
    }
}
