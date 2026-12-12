package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.data.journal.ExportSession
import ir.metromax.model.CellObservation
import ir.metromax.model.GpsFix
import ir.metromax.model.MotionState
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.tracking.SurfaceWatch
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.text.SimpleDateFormat

/**
 * Debugging one ride: replays an exported file through the engine exactly as the app ran it, trips
 * included (every "trip_set" of the recording starts that trip at that moment), and writes what the
 * engine would say now next to what the app said then.
 *
 *     ./gradlew :app:testDebugUnitTest --tests "*RideReplayTest*" -Dmetromax.ride=D:/path/ride.json
 *
 * Without the property the newest file of data/processed is used. Report:
 * android/app/build/reports/ride.txt. It asserts nothing: it is a microscope, not a gate
 * ([ReplayTest] is the gate).
 */
class RideReplayTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")
    private val json = Json { ignoreUnknownKeys = true }
    private val clock = SimpleDateFormat("MM-dd HH:mm:ss")

    @Test
    fun replayOneRide() {
        val file = System.getProperty("metromax.ride")?.let(::File)
            ?: File(repo, "data/processed").listFiles { f -> f.name.endsWith(".json") }
                ?.maxByOrNull { it.lastModified() }
        assumeTrue(file != null && file.exists())
        val ref = ReplayTest().loadReferenceForTmp()
        val name = { id: Int? -> id?.let { ref.network.stationById[it]?.nameEn ?: "#$it" } ?: "-" }
        val out = StringBuilder("ride file: ${file!!.name}\n")
        for (session in json.decodeFromString(ExportDoc.serializer(), file.readText()).sessions) {
            if (session.scans.size < MIN_SCANS) continue
            out.appendLine(
                "\n=== session ${session.id.take(8)} (${session.mode}), ${session.scans.size} scans, from ${
                    clock.format(
                        session.startedAt
                    )
                }"
            )
            out.appendLine("--- the engine now")
            replay(session, ref.metro, ref.knowledge, out, name)
            out.appendLine("--- the app then")
            session.events.filter { it.type in SHOWN }.forEach {
                out.appendLine(
                    "  ${clock.format(it.t)}  ${it.type} ${name(it.stationId)} ${
                        it.detail.orEmpty().take(90)
                    }"
                )
            }
        }
        File(repo, "android/app/build/reports").mkdirs()
        File(repo, "android/app/build/reports/ride.txt").writeText(out.toString())
        println(out)
    }

    private fun replay(
        session: ExportSession,
        network: ir.metromax.model.MetroNetwork,
        knowledge: CellKnowledge,
        out: StringBuilder,
        name: (Int?) -> String
    ) {
        val engine = TrackingEngine(network, knowledge)
        val surface = SurfaceWatch()
        val trips =
            session.events.filter { (it.type == "trip_set" && it.stationId != null) || it.type == "trip_cleared" }
                .sortedBy { it.t }.toMutableList()
        var unknownFrom = 0L
        // -Dmetromax.flips=1: also print every change of the engine's station next to the station the person marked, to see short wrong jumps.
        val showFlips = System.getProperty("metromax.flips") != null
        val truth = session.marks.sortedBy { it.t }.toMutableList()
        var truthNow: Int? = null
        var estimateNow: Int? = null
        // When the train last stopped (the scan its motion turned STILL): how long it had stood when each arrival was announced.
        var stillSince: Long? = null
        for (scan in session.scans) {
            while (trips.isNotEmpty() && trips.first().t <= scan.t) {
                val t = trips.removeAt(0)
                surface.reset()
                if (t.type == "trip_cleared") {
                    engine.clearTrip()
                    out.appendLine("  ${clock.format(scan.t)}  trip cleared")
                    continue
                }
                // A destination outside the metro (a BRT stop) is not this engine's trip.
                if (network.stationById.containsKey(t.stationId)) {
                    val options = t.detail.orEmpty().split(' ')
                        .associate { it.substringBefore('=') to it.substringAfter('=', "") }
                    engine.startTrip(
                        Trip(
                            t.stationId!!, alarmStopsBefore = options["alarm"]?.toIntOrNull() ?: 0,
                            originId = options["origin"]?.toIntOrNull()
                        )
                    )
                    out.appendLine("  ${clock.format(scan.t)}  trip to ${name(t.stationId)}")
                }
            }
            val snapshot = RadioSnapshot(scan.t, emptyList(), scan.cells.mapNotNull { c ->
                val rat = Rat.entries.firstOrNull { it.name == c.rat } ?: return@mapNotNull null
                CellObservation(
                    c.slot,
                    c.mcc,
                    c.mnc,
                    rat,
                    c.reg,
                    c.area,
                    c.cid,
                    c.pci,
                    c.arfcn,
                    c.rsrp,
                    c.rsrq
                )
            })
            // The recorded fix (surveys record one with every scan), given its share as in the app.
            val fix = scan.gps?.let { g ->
                GpsFix(
                    scan.t - (g.ageMs ?: 0L),
                    g.lat,
                    g.lon,
                    g.acc,
                    g.speed
                )
            }
            val update = engine.onScan(snapshot, surfaceFix = fix)
            if (update.estimate.motion == MotionState.STILL) {
                if (stillSince == null) stillSince = scan.t
            } else stillSince = null
            if (update.estimate.trip != null) {
                surface.check(network, update.estimate, fix, scan.t)?.let { station ->
                    out.appendLine("  ${clock.format(scan.t)}  NEAR ${name(station)} motion=${update.estimate.motion}")
                }
            }
            if (showFlips) {
                while (truth.isNotEmpty() && truth.first().t <= scan.t) {
                    val mark = truth.removeAt(0)
                    if (mark.stationId != truthNow) {
                        truthNow = mark.stationId
                        out.appendLine("  ${clock.format(scan.t)}  [truth]    ${name(truthNow)}")
                    }
                }
                if (update.estimate.stationId != estimateNow) {
                    estimateNow = update.estimate.stationId
                    out.appendLine(
                        "  ${clock.format(scan.t)}  [estimate] ${name(estimateNow)} p=${
                            "%.2f".format(
                                update.estimate.probability
                            )
                        }"
                    )
                }
            }
            // Stretches on cells that name no station: where the data has a hole.
            val blind = update.estimate.knownServing == 0 && update.estimate.unknownServing > 0
            if (blind && unknownFrom == 0L) unknownFrom = scan.t
            if (!blind && unknownFrom != 0L) {
                if (scan.t - unknownFrom >= BLIND_SHOWN_MS) out.appendLine(
                    "  ${
                        clock.format(
                            unknownFrom
                        )
                    }  (${(scan.t - unknownFrom) / 1000} s on unknown cells)"
                )
                unknownFrom = 0L
            }
            for (event in update.events) {
                val text = when (event) {
                    is EngineEvent.Arrived -> "arrived ${name(event.stationId)}  p=${
                        "%.2f".format(
                            update.estimate.probability
                        )
                    } next=${name(update.estimate.nextStationId)}" +
                            (stillSince?.let { "  (train had stood ${(scan.t - it) / 1000} s)" }
                                ?: "")

                    is EngineEvent.OffRoute -> "OFF ROUTE at ${name(event.stationId)} expected=${
                        name(
                            event.expectedNextId
                        )
                    } wrongDirection=${event.wrongDirection}"

                    is EngineEvent.Overdue -> "OVERDUE after ${name(event.fromStationId)}, ${
                        name(
                            event.expectedNextId
                        )
                    } has not come"

                    is EngineEvent.PreAlarm -> "pre-alarm, ${event.stopsLeft} stops to ${name(event.destinationId)}"
                    is EngineEvent.DestinationReached -> "DESTINATION ${name(event.destinationId)}"
                }
                out.appendLine("  ${clock.format(scan.t)}  $text")
            }
        }
    }

    private companion object {
        const val MIN_SCANS = 30
        const val BLIND_SHOWN_MS = 60_000L
        val SHOWN = setOf(
            "arrived",
            "off_route",
            "pre_alarm",
            "destination",
            "trip_set",
            "trip_cleared",
            "auto_stop",
            "stall"
        )
    }
}
