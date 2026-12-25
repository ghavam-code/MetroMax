package ir.metromax.engine

import ir.metromax.model.GpsFix
import ir.metromax.model.TransitMode
import ir.metromax.model.distanceM
import ir.metromax.notify.NearNotice
import ir.metromax.notify.VoiceClips
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.Place
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.boardingStop
import ir.metromax.planner.initialWalk
import ir.metromax.planner.plannedRideStops
import ir.metromax.planner.tripLegs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Synthetic hospital-area start: a coordinate about 300 m from the first BRT stop, then the
 * planned BRT ride and the metro transfer. No personal GPS trace is stored.
 */
class HospitalRouteReplayTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    @Test
    fun geographicHospitalStartDoesNotAnnounceEarlyAndKeepsThePlannedOrder() {
        val ref = ReplayTest().loadReferenceForTmp()
        val network = ref.network
        val busStop = network.stationById.getValue(5064)
        val destination = network.stationById.getValue(101)
        val from = Place("", busStop.lat!! + 0.0027, busStop.lon!!)
        val target = Place(destination.nameFa, destination.lat!!, destination.lon!!, destination.id)
        val plan = requireNotNull(TripPlanner(network, ref.lineTimes).plan(from, target, 9 * 3600))
        val legs = plan.tripLegs { network.lineById[it]?.mode }
        val guide = GuidedWay(7, from, target, plan)
        assertNull(from.stationId)
        assertEquals(5064, guide.boardingStop())
        assertTrue(guide.initialWalk(5064) != null)
        assertEquals(TransitMode.BRT, legs.first().mode)
        assertEquals(listOf(5064, 5063, 5062), legs.first().stationIds.take(3))
        assertEquals(TransitMode.METRO, legs.last().mode)
        assertTrue(legs.last().stationIds.contains(142))
        assertEquals(101, legs.last().stationIds.last())

        val bus = requireNotNull(ref.brt)
        val stops = legs.first().stationIds
        val positions = stops.filter { it in bus.stationById }
            .associateWith { id -> bus.stationById.getValue(id).let { it.lat!! to it.lon!! } }
        val tracker = BrtTracker(bus, positions, plannedStops = guide.plannedRideStops())
        tracker.startTrip(WayLegs(Trip(destination.id, legs = legs)).legTrip(), walking = true)
        val log = StringBuilder()
        log.appendLine("synthetic hospital start; no personal coordinates")
        log.appendLine("board=${guide.boardingStop()} walk=${guide.initialWalk(5064)}")
        log.appendLine("brtStops=${stops.joinToString()} metro=${legs.last().stationIds.joinToString()}")
        val terminal = tracker.currentEstimate().trip?.boardingRoute(network)?.stopIds?.lastOrNull()
        log.appendLine("brtTerminal=$terminal name=${terminal?.let { network.stationById[it]?.nameFa }}")
        assertEquals(5054, terminal)
        assertEquals("پایانه خاوران", network.stationById.getValue(terminal!!).nameFa)
        val walkClips = VoiceClips.of(5064, "p_walk", null, null) { true }
        log.appendLine("voiceWalk=$walkClips")
        assertEquals(listOf("p_walk", "s5064"), walkClips)

        fun metres(id: Int, lat: Double, lon: Double) =
            distanceM(lat, lon, positions.getValue(id).first, positions.getValue(id).second)

        fun step(label: String, at: Long, lat: Double, lon: Double, accuracy: Float): EngineUpdate {
            val update = tracker.onFix(GpsFix(at, lat, lon, accuracy), at)
            val arrived = update.events.filterIsInstance<EngineEvent.Arrived>().map { it.stationId }
            val near = update.nearStop
            val notice = near?.let {
                NearNotice.kind(
                    getOff = it == stops.last() || it == destination.id,
                    destination = it == destination.id,
                )
            }
            log.appendLine(
                "t=$at $label acc=$accuracy dist5064=${"%.1f".format(metres(5064, lat, lon))} " +
                    "station=${update.estimate.stationId} next=${update.estimate.nextStationId} " +
                    "arrived=$arrived near=$near notice=$notice"
            )
            return update
        }

        val first = positions.getValue(5064)
        val far = step("walk-300", 4_000, first.first + 0.0027, first.second, 12f)
        assertTrue(far.events.isEmpty())
        assertNull(far.estimate.stationId)
        val mid = step("walk-177-poor", 7_000, first.first + 0.0016, first.second, 65f)
        assertTrue(mid.events.isEmpty())
        val precise = step("walk-177", 10_000, first.first + 0.0016, first.second, 12f)
        assertTrue(precise.events.isEmpty())
        assertNull(precise.estimate.stationId)
        val arrived = step("arrive-5064", 25_000, first.first, first.second, 8f)
        assertEquals(listOf(5064), arrived.events.filterIsInstance<EngineEvent.Arrived>().map { it.stationId })
        val clips = VoiceClips.of(5064, null, terminal, null) { true }
        log.appendLine("voiceArrive=$clips")
        assertEquals(listOf("s5064", "p_towards", "s$terminal"), clips)
        log.appendLine("voiceMid5063=${VoiceClips.of(5063, null, null, null) { true }}")
        log.appendLine("voiceTransfer5062=${VoiceClips.of(5062, "p_transfer", null, null) { true }}")
        log.appendLine("voiceWalkBasij=${VoiceClips.of(142, "p_walk", null, null) { true }}")
        log.appendLine("voiceMetroBoard=${VoiceClips.of(142, null, 127, null) { true }}")
        assertTrue(step("hold-5064", 28_000, first.first, first.second, 8f).events.none { it is EngineEvent.Arrived })

        for ((id, time) in stops.drop(1).mapIndexed { i, id -> id to 90_000L + i * 60_000L }) {
            val (lat, lon) = positions.getValue(id)
            val reached = step("arrive-$id", time, lat, lon, 9f)
            assertEquals(1, reached.events.filterIsInstance<EngineEvent.Arrived>().count { it.stationId == id })
            assertFalse(step("hold-$id", time + 3_000, lat, lon, 9f).events.any { it is EngineEvent.Arrived })
        }

        val journey = WayLegs(Trip(destination.id, legs = legs))
        assertTrue(journey.ended(stops.last()))
        assertEquals(TransitMode.METRO, journey.current.mode)
        val metroTrip = journey.legTrip()
        val metro = TripTracker(network, journey.current.stationIds)
        metro.start(metroTrip, metroTrip.originId)
        val metroTerminal = metro.progress()?.boardingRoute(network)?.stopIds?.lastOrNull()
        log.appendLine(
            "metroBoard=${metroTrip.originId} metroTerminal=$metroTerminal " +
                "name=${metroTerminal?.let { network.stationById[it]?.nameFa }} dest=${metroTrip.destinationId}"
        )
        assertEquals(142, metroTrip.originId)
        assertEquals(101, metroTrip.destinationId)
        if (metroTerminal != null) {
            assertEquals("میدان کتاب", network.stationById[metroTerminal]?.nameFa)
        }
        val out = File(repo, "work/brt-trip-performance-qa/replay/results")
        out.mkdirs()
        File(out, "hospital-synthetic.txt").writeText(log.toString())
    }
}
