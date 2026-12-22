package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.data.journal.ExportSession
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.detection.TransitModeDetector
import ir.metromax.model.*
import ir.metromax.tracking.*
import ir.metromax.tracking.contract.MixedRoute
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Reconstruct the initial plan from explicit endpoints. Recorded decisions and marks never drive a scan. */
class MixedReplayTest {
    @Test
    fun compareTransferPolicy() {
        val path = System.getProperty("metromax.ride") ?: return
        val input = File(path)
        val config = File(input.parentFile, "mixed.config")
        assumeTrue(config.isFile)
        val (origin, destination, alarm) = config.readLines().map(String::toInt)
        val session = Json { ignoreUnknownKeys = true }
            .decodeFromString(ExportDoc.serializer(), input.readText()).sessions.single()
        val ref = ReplayTest().loadReferenceForTmp()
        val plan = requireNotNull(AutomaticRerouting().correctedRoute(
            Trip(destination, alarm, origin), origin, ref, null, session.startedAt
        )).first
        require(plan.destinationId == destination)
        for (policy in listOf("before", "after")) {
            val result = Run(ref, policy == "after").play(session, plan)
            File(input.parentFile, "$policy.tsv").writeText(result)
        }
    }

    /** Each pass owns all state, including GPS filtering, dwell timers and the mixed itinerary cursor. */
    private class Run(val ref: ReferenceData, val guarded: Boolean) {
        private val metro = TrackingEngine(ref.metro, ref.knowledge)
        private val detector = TransitModeDetector(ref.metro, ref.brt, ref.knowledge)
        private val filter = GpsJamFilter()
        private val surface = SurfaceWatch()
        private val positions = ref.brt?.stations.orEmpty().filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        private val gps = GpsPositioning(positions)
        private val legs = RideLegTransitions()
        private val routing = AutomaticRerouting()
        private val out = StringBuilder()
        private var bus: BrtTracker? = null
        private lateinit var trip: Trip
        private var now = 0L
        private var finished = false
        private var lastAttempt = 0L
        private var lastStation: Int? = null

        private fun log(kind: String, id: Int) {
            out.appendLine("$now\t$kind\t$id\t" + ref.network.stationById[id]?.nameFa.orEmpty())
        }

        /** Only confirmed transfers or a new plan replace an active tracker. */
        private fun begin(start: RideLegTransitions.LegStart?) {
            val part = start?.trip ?: trip
            val stops = start?.leg?.stationIds ?: trip.legs.singleOrNull()?.stationIds.orEmpty()
            val isBus = start?.leg?.mode == TransitMode.BRT ||
                (start == null && ref.brt?.stationById?.containsKey(part.destinationId) == true)
            surface.reset()
            metro.clearTrip()
            if (isBus) {
                bus = BrtTracker(requireNotNull(ref.brt), positions, plannedStops = stops)
                bus!!.startTrip(part, start?.transferFromId?.let { ref.network.stationById[it] })
            } else {
                bus = null
                metro.startTrip(part)
            }
            log(if (isBus) "bus" else "metro", part.destinationId)
        }

        /** Removing just the previous leg reproduces the former eligibility check while retaining the next leg. */
        private fun correct(decision: ir.metromax.engine.detection.DetectionDecision): Boolean {
            val route = legs.route
            val visible = if (guarded || route == null) route else MixedRoute(route.legs.drop(route.active), 0)
            val id = decision.station ?: return false
            if (!routing.eligible(decision, bus != null, visible)) return false
            if (lastStation == id && now - lastAttempt < RETRY_MS) return false
            lastStation = id
            lastAttempt = now
            val next = routing.correctedRoute(trip, id, ref, null, now)?.first ?: return false
            check(next.destinationId == trip.destinationId)
            trip = next
            log("reroute", id)
            if (decision.mode == TransitMode.METRO) metro.confirmDetected(id)
            begin(legs.reset(next))
            return true
        }

        /** Simulated time comes only from the recording. Keep processing observations after arrival. */
        fun play(session: ExportSession, plan: Trip): String {
            now = session.startedAt
            trip = plan
            begin(legs.reset(plan))
            for (scan in session.scans) {
                now = scan.t
                val snapshot = RadioSnapshot(now, emptyList(), scan.cells.mapNotNull { c ->
                    val rat = Rat.entries.firstOrNull { it.name == c.rat } ?: return@mapNotNull null
                    CellObservation(c.slot, c.mcc, c.mnc, rat, c.reg, c.area, c.cid, c.pci, c.arfcn, c.rsrp, c.rsrq)
                })
                val raw = scan.gps?.let { GpsFix(now - (it.ageMs ?: 0L), it.lat, it.lon, it.acc, it.speed) }
                val fix = filter.accept(raw)
                val stop = fix?.takeIf { now - it.timeMillis in 0..AGE_MS && it.accuracyM <= ACC_M }
                    ?.let(gps::nearest)?.takeIf { it.second <= BRT_SNAP_M }?.first
                val decision = detector.observe(snapshot, raw, fix, stop, scan.pressure)
                val rail = metro.onScan(snapshot, surfaceFix = fix, cellStations = if (bus == null) null
                    else if (decision.confirmed && decision.mode == TransitMode.METRO) setOfNotNull(decision.station)
                    else emptySet())
                val update = bus?.onFix(fix, now) ?: rail
                log("scan", update.estimate.stationId ?: -1)
                if (finished || correct(decision)) continue
                val handover = when {
                    !decision.confirmed -> null
                    bus == null && decision.mode == TransitMode.BRT -> legs.confirmedBus(stop)
                    bus != null && decision.mode == TransitMode.METRO -> decision.station?.let(legs::confirmedMetro)
                    else -> null
                }
                if (handover != null) {
                    begin(handover)
                    continue
                }
                (update.nearStop ?: if (bus == null) surface.check(ref.metro, rail.estimate, fix, now) else null)
                    ?.let { log("near", it) }
                for (event in update.events) when (event) {
                    is EngineEvent.Arrived -> log("arrival", event.stationId)
                    is EngineEvent.PreAlarm -> log("alarm", event.destinationId)
                    is EngineEvent.OffRoute -> log("off", event.stationId)
                    is EngineEvent.Overdue -> log("late", event.fromStationId)
                    is EngineEvent.DestinationReached -> {
                        val result = legs.arrived(event.destinationId, trip.destinationId)
                        result.next?.let(::begin)
                        if (!result.handled) {
                            log("end", event.destinationId)
                            finished = true
                        }
                    }
                }
            }
            return out.toString()
        }
    }

    private companion object {
        const val AGE_MS = 10_000L
        const val ACC_M = 100f
        const val RETRY_MS = 30_000L
    }
}
