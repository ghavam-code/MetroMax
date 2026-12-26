package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.data.journal.ExportSession
import ir.metromax.data.journal.MarkKind
import ir.metromax.data.reference.CellStationEntity
import ir.metromax.data.reference.LineEntity
import ir.metromax.data.reference.MetaEntity
import ir.metromax.data.reference.NeighborStationEntity
import ir.metromax.data.reference.ReferenceBuilder
import ir.metromax.data.reference.ReferenceData
import ir.metromax.data.reference.ReferenceRows
import ir.metromax.data.reference.RouteEntity
import ir.metromax.data.reference.RouteStopEntity
import ir.metromax.data.reference.StationEntity
import ir.metromax.data.reference.TrackBendEntity
import ir.metromax.data.reference.TtPatternEntity
import ir.metromax.data.reference.TtPatternStopEntity
import ir.metromax.data.reference.TtTripEntity
import ir.metromax.model.CellObservation
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.TrainMatcher
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * Replays the rides recorded on real phones (the JSON files in data/processed) through the engine,
 * against the reference DB shipped in the APK, and measures how quickly and how correctly
 * stations are announced. Ground truth = the user's survey marks and "yes" answers.
 * Report: android/app/build/reports/replay.txt. Skipped when the files are not there.
 */
class ReplayTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    // -Dmetromax.db=<metro.db> and -Dmetromax.rides=<folder of exports> replay other data (e.g. a ride against the DB made before it was learned).
    private val dbFile = System.getProperty("metromax.db")?.let(::File) ?: File(
        repo,
        "android/app/src/main/assets/database/metro.db"
    )
    private val rides =
        System.getProperty("metromax.rides")?.let(::File) ?: File(repo, "data/processed")
    private val json = Json { ignoreUnknownKeys = true }

    /** Engine variants compared side by side; the first is the shipped default. */
    private val variants = linkedMapOf(
        "shipped" to EngineConfig(),
        // The first station's wait with a single witness (owner, Dec 2026: could it be shorter?).
        "lonely first station 20" to EngineConfig(firstLonelyScore = 20),
        "lonely first station 16" to EngineConfig(firstLonelyScore = 16),
        "lonely first station 12" to EngineConfig(firstLonelyScore = 12),
        "lonely first station 8" to EngineConfig(firstLonelyScore = 8),
        "without the first-station rule" to EngineConfig(
            firstMinProbability = 0.6,
            firstConfirmScans = 2,
            firstMinWitnesses = 1,
            firstLonelyScore = 0
        ),
        "without base-station fallback" to EngineConfig(baseStationFactor = 0.0),
        "other base station >= -88 (before)" to EngineConfig(
            otherBaseStationMinDbm = -88,
            unwitnessedNeedsStill = false
        ),
        "without the standing-still rule" to EngineConfig(unwitnessedNeedsStill = false),
        "standing-still rule, -88" to EngineConfig(otherBaseStationMinDbm = -88),
        "before (v0.1)" to EngineConfig(
            signalWeighting = false,
            directionBias = 1.0,
            meanHopSeconds = 100.0
        ),
        "signal only" to EngineConfig(directionBias = 1.0, meanHopSeconds = 100.0),
        "direction only" to EngineConfig(signalWeighting = false, meanHopSeconds = 100.0),
        "signal+direction, hop 100" to EngineConfig(meanHopSeconds = 100.0),
    )

    @Test
    fun replayRecordedRides() {
        assumeTrue(dbFile.exists() && rides.isDirectory)
        val ref = loadReference(dbFile)
        val sessions = rides.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sorted()
            .flatMap { json.decodeFromString(ExportDoc.serializer(), it.readText()).sessions }
            .filter { groundTruth(it).size >= 2 }
        assumeTrue(sessions.isNotEmpty())

        val report = StringBuilder()
        var wrongInDefault = -1
        for ((name, config) in variants) {
            val results = sessions.map { replay(ref, it, config) }
            val delays = results.flatMap { r -> r.stops.mapNotNull { it.delaySeconds } }.sorted()
            val missed = results.sumOf { r -> r.stops.count { it.delaySeconds == null } }
            val wrong = results.sumOf { it.wrongArrivals.size }
            val nextChecked = results.flatMap { r -> r.stops.mapNotNull { it.nextCorrect } }
            if (wrongInDefault < 0) wrongInDefault = wrong
            val firsts = results.mapNotNull { it.first }
            report.appendLine(
                "--- $name: FIRST station of a tracking: ${firsts.count { it.onRide }} on the ride, " +
                    "${firsts.count { !it.onRide }} wrong, ${results.size - firsts.size} none, of ${results.size} rides" +
                    (firsts.mapNotNull { it.afterSeconds }.sorted().let { d ->
                        if (d.isEmpty()) "" else "; time to first station median ${
                            d.pct(0.5)
                        }s max ${d.last()}s"
                    })
            )
            report.appendLine(
                "=== $name: stations ${delays.size + missed}, missed $missed, wrong arrivals $wrong, " +
                    "delay median ${delays.pct(0.5)}s p90 ${delays.pct(0.9)}s max ${delays.lastOrNull()}s, " +
                    "next station right ${nextChecked.count { it }}/${nextChecked.size}"
            )
            for (r in results) {
                report.appendLine("  ride ${r.sessionId.take(8)} (${r.mode})")
                for (s in r.stops) {
                    report.appendLine(
                        "    %-22s delay %5s  next %-5s %s".format(
                            ref.network.stationById[s.stationId]?.nameEn ?: s.stationId,
                            s.delaySeconds?.let { "${it}s" } ?: "MISSED",
                            when (s.nextCorrect) {
                                true -> "ok"; false -> "WRONG"; null -> "-"
                            },
                            s.vsMarkSeconds?.let { "vs tap ${if (it >= 0) "+" else ""}${it}s" }
                                .orEmpty(),
                        )
                    )
                }
                r.wrongArrivals.forEach { report.appendLine("    wrong arrival: ${ref.network.stationById[it]?.nameEn}") }
            }
        }
        report.appendLine("=== timetable (shipped engine): train identification and arrival-time error")
        val etaErrors =
            sessions.flatMap { scheduleReplay(ref, it, variants.values.first(), report) }.sorted()
        if (etaErrors.isNotEmpty()) {
            report.appendLine(
                "  ETA error to the final station: median ${etaErrors.pct(0.5)}s p90 ${
                    etaErrors.pct(
                        0.9
                    )
                }s max ${etaErrors.last()}s over ${etaErrors.size} predictions"
            )
        }
        File(repo, "android/app/build/reports").mkdirs()
        File(
            repo,
            "android/app/build/reports/" + (System.getProperty("metromax.report")
                ?: "replay") + ".txt"
        ).writeText(report.toString())
        println(report)
        // The shipped engine must never announce a station that was not on the ride.
        assertEquals(0, wrongInDefault)
    }

    // ------------------------------------------------------------------ replay

    /** [vsMarkSeconds]: announcement minus the user's survey tap (doors open); negative = earlier. */
    private class Stop(
        val stationId: Int,
        val delaySeconds: Long?,
        val nextCorrect: Boolean?,
        val vsMarkSeconds: Long? = null
    )

    private class First(val stationId: Int, val onRide: Boolean, val afterSeconds: Long?)
    private class RideResult(
        val sessionId: String,
        val mode: String,
        val stops: List<Stop>,
        val wrongArrivals: List<Int>,
        val first: First? = null
    )

    private class Arrival(val t: Long, val stationId: Int, val next: Int?, val travelRoute: String?)

    /** Stations the user confirmed, in order (repeated marks of one station collapse). */
    private fun groundTruth(session: ExportSession): List<Pair<Long, Int>> =
        session.marks.filter { it.kind == MarkKind.ARRIVED || it.kind == MarkKind.CONFIRM_YES }
            .sortedBy { it.t }
            .map { it.t to it.stationId }
            .fold(mutableListOf()) { acc, m -> if (acc.lastOrNull()?.second != m.second) acc += m; acc }

    private fun replay(
        ref: ReferenceData,
        session: ExportSession,
        config: EngineConfig
    ): RideResult {
        val engine =
            TrackingEngine(ref.metro, ref.knowledge, config)   // as the app: the metro alone
        val arrivals = mutableListOf<Arrival>()
        val snapshots = session.scans.map { scan ->
            RadioSnapshot(scan.t, emptyList(), scan.cells.mapNotNull { c ->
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
        }
        for ((scan, snapshot) in session.scans.zip(snapshots)) {
            // The recorded fix (surveys record one with every scan), given its share as in the app.
            val update = engine.onScan(snapshot, surfaceFix = scan.gps?.let { g ->
                ir.metromax.model.GpsFix(scan.t - (g.ageMs ?: 0L), g.lat, g.lon, g.acc, g.speed)
            })
            update.events.filterIsInstance<EngineEvent.Arrived>().forEach {
                arrivals += Arrival(
                    scan.t, it.stationId, update.estimate.nextStationId ?: it.nextStationId,
                    update.estimate.travelRouteId
                )
            }
        }

        val truth = groundTruth(session)
        // Onset = first scan after the previous station whose serving cell belongs to this one:
        // the earliest moment the phone could possibly know.
        var searchFrom = 0
        var lastArrival = Long.MIN_VALUE
        val stops = truth.mapIndexed { i, (markT, station) ->
            val onsetIdx = (searchFrom until snapshots.size).firstOrNull { k ->
                snapshots[k].serving.any { c ->
                    c.servingKey?.let(ref.knowledge::forServing).orEmpty()
                        .any { it.stationId == station }
                }
            }
            val onset = onsetIdx?.let { snapshots[it].timeMillis }
            if (onsetIdx != null) searchFrom = onsetIdx + 1
            val arrival =
                arrivals.firstOrNull { it.stationId == station && it.t >= lastArrival && (onset == null || it.t >= onset - 60_000) }
            if (arrival != null) lastArrival = arrival.t
            val expectedNext = truth.getOrNull(i + 1)?.second
            Stop(
                stationId = station,
                delaySeconds = if (arrival != null && onset != null) maxOf(
                    0,
                    (arrival.t - onset) / 1000
                ) else null,
                nextCorrect = if (arrival == null || expectedNext == null || arrival.next == null) null
                else arrival.next == expectedNext,
                vsMarkSeconds = if (session.mode == "survey" && arrival != null) (arrival.t - markT) / 1000 else null,
            )
        }
        val onRide = truth.map { it.second }.toSet()
        lastArrivals = arrivals.filter { it.stationId in onRide }
        val firstArrival = arrivals.firstOrNull()
        val first = firstArrival?.let {
            First(
                it.stationId,
                it.stationId in onRide,
                session.scans.firstOrNull()?.let { s -> (it.t - s.t) / 1000 })
        }
        return RideResult(
            session.id,
            session.mode,
            stops,
            arrivals.map { it.stationId }.filter { it !in onRide },
            first
        )
    }

    private var lastArrivals: List<Arrival> = emptyList()

    /**
     * Timetable check of one ride: at every arrival, which scheduled train the matcher picks
     * and how far the predicted arrival at the ride's last station is from the real one.
     */
    private fun scheduleReplay(
        ref: ReferenceData,
        session: ExportSession,
        config: EngineConfig,
        report: StringBuilder
    ): List<Long> {
        replay(ref, session, config)
        val arrivals = lastArrivals
        if (arrivals.size < 3 || ref.timetable.isEmpty) return emptyList()
        val matcher = TrainMatcher(ref.network, ref.timetable)
        val advisor = ScheduleAdvisor(ref.network, ref.timetable)
        val final = arrivals.last()
        val errors = mutableListOf<Long>()
        report.appendLine(
            "  ride ${session.id.take(8)}: final ${ref.network.stationById[final.stationId]?.nameEn} at ${
                TehranClock.hhmm(
                    TehranClock.secondOfDay(final.t)
                )
            }"
        )
        for (a in arrivals.dropLast(1)) {
            val nowS = TehranClock.secondOfDay(a.t)
            val day = TehranClock.dayType(a.t)
            val match = matcher.onArrival(a.stationId, a.travelRoute, nowS, day)
            val plan = ref.network.plan(a.stationId, final.stationId) ?: continue
            val eta = advisor.journey(plan, match, nowS, day)?.arriveS
            val actual = TehranClock.secondOfDay(final.t)
            val err = eta?.let { (it - actual).toLong() }
            if (err != null) errors += kotlin.math.abs(err)
            report.appendLine(
                "    %-22s train %-12s eta %s  error %s".format(
                    ref.network.stationById[a.stationId]?.nameEn,
                match?.let { "#${it.train.tripNo} ${if (it.delayS >= 0) "+" else ""}${it.delayS}s${if (it.reliable) "" else " (off)"}" }
                    ?: "-",
                eta?.let { TehranClock.hhmm(it) } ?: "-",
                err?.let { "${if (it >= 0) "+" else ""}${it}s" } ?: "-"))
        }
        return errors
    }

    private fun List<Long>.pct(q: Double): Long? =
        if (isEmpty()) null else this[((size - 1) * q).toInt()]

    // ------------------------------------------------------------------ reference DB via JDBC

    /** The reference data shipped in the APK, for the other replay tools ([RideReplayTest]). */
    internal fun loadReferenceForTmp() = loadReference(dbFile)

    private fun loadReference(file: File): ReferenceData = ReferenceBuilder.build(loadRows(file))

    /** The raw rows of the shipped database, for tests that cut or read them their own way. */
    internal fun shippedRows(): ReferenceRows = loadRows(dbFile)

    private fun loadRows(file: File): ReferenceRows =
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { db ->
            fun <T> rows(sql: String, map: (ResultSet) -> T): List<T> =
                db.createStatement().use { st ->
                    st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(map(rs)) } }
                }

            fun ResultSet.intOrNull(c: String) = getInt(c).takeUnless { wasNull() }
            fun ResultSet.doubleOrNull(c: String) = getDouble(c).takeUnless { wasNull() }

            // Old database overrides predate the per-platform flags used by GPS.
            fun ResultSet.hasColumn(name: String): Boolean =
                (1..metaData.columnCount).any { metaData.getColumnLabel(it) == name }
            ReferenceRows(
                lines = rows("SELECT * FROM line") {
                    LineEntity(
                        it.getString("id"),
                        it.getString("ref"),
                        it.getString("name_fa"),
                        it.getString("name_en"),
                        it.getString("color"),
                        if (it.hasColumn("network")) it.getString("network") else "",
                        if (it.hasColumn("active")) it.getInt("active") else 1
                    )
                },
                stations = rows("SELECT * FROM station") {
                    StationEntity(
                        it.getInt("id"),
                        it.getString("name_fa"),
                        it.getString("name_en"),
                        it.doubleOrNull("lat"),
                        it.doubleOrNull("lon"),
                        it.intOrNull("underground"),
                        it.doubleOrNull("map_x"),
                        it.doubleOrNull("map_y"),
                        if (it.hasColumn("surface")) it.getInt("surface") else 0,
                        if (it.hasColumn("active")) it.getInt("active") else 1
                    )
                },
                routes = rows("SELECT * FROM route") {
                    RouteEntity(
                        it.getString("id"),
                        it.getString("line_id"),
                        it.getString("name_fa"),
                        it.getString("name_en")
                    )
                },
                geoTracks = if (rows("SELECT name FROM sqlite_master WHERE name='geo_track'") { it.getString(1) }.isEmpty())
                    emptyList() else rows("SELECT * FROM geo_track") {
                    ir.metromax.data.reference.GeoTrackEntity(
                        it.getString("line_id"), it.getInt("station_a"), it.getInt("station_b"),
                        it.getInt("seq"), it.getDouble("lat"), it.getDouble("lon")
                    )
                },
                routeStops = rows("SELECT * FROM route_stop") {
                    RouteStopEntity(
                        it.getString("route_id"),
                        it.getInt("seq"),
                        it.getInt("station_id"),
                        it.getInt("service"),
                        if (it.hasColumn("surface")) it.getInt("surface") else 0
                    )
                },
                cellStations = rows("SELECT * FROM cell_station") {
                    CellStationEntity(
                        it.getString("mcc"),
                        it.getString("mnc"),
                        it.getString("rat"),
                        it.getLong("cid"),
                        it.getInt("station_id"),
                        it.getDouble("p"),
                        it.getInt("samples"),
                        it.getString("line_id"),
                        it.getString("route_id")
                    )
                },
                neighborStations = rows("SELECT * FROM neighbor_station") {
                    NeighborStationEntity(
                        it.getString("mcc"),
                        it.getString("mnc"),
                        it.getString("rat"),
                        it.getInt("arfcn"),
                        it.getInt("pci"),
                        it.getInt("station_id"),
                        it.getDouble("p"),
                        it.getInt("samples")
                    )
                },
                meta = rows("SELECT * FROM meta") {
                    MetaEntity(
                        it.getString("key"),
                        it.getString("value")
                    )
                },
                trackBends = rows("SELECT * FROM track_bend") {
                    TrackBendEntity(
                        it.getString("line_id"),
                        it.getInt("station_a"),
                        it.getInt("station_b"),
                        it.getInt("seq"),
                        it.getDouble("x"),
                        it.getDouble("y")
                    )
                },
                ttPatterns = rows("SELECT * FROM tt_pattern") {
                    TtPatternEntity(
                        it.getInt("id"), it.getString("route_id"), it.getString("day_type"),
                        if (it.hasColumn("express")) it.getInt("express") else 0
                    )
                },
                ttPatternStops = rows("SELECT * FROM tt_pattern_stop") {
                    TtPatternStopEntity(
                        it.getInt("pattern_id"),
                        it.getInt("seq"),
                        it.getInt("station_id"),
                        it.getInt("offset_s")
                    )
                },
                ttTrips = rows("SELECT * FROM tt_trip") {
                    TtTripEntity(
                        it.getInt("pattern_id"),
                        it.getInt("trip_no"),
                        it.getInt("start_s")
                    )
                },
            )
        }
}
