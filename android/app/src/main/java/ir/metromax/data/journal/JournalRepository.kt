package ir.metromax.data.journal

import android.os.Build
import ir.metromax.engine.Estimate
import ir.metromax.model.GpsFix
import ir.metromax.model.MotionReading
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import ir.metromax.model.ServingKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class JournalRepository(private val dao: JournalDao) {

    val stats: Flow<JournalStats> = dao.stats()

    private val lifecycle = Mutex()
    private var recovered = false
    /** True while the last session of an outing is still being closed; export must not recover it as a crash. */
    @Volatile
    var outingClosing: Boolean = false
        private set

    /** The service is ending: keep export waiting until [releaseOuting] after the last session is closed. */
    fun holdOuting() {
        outingClosing = true
    }

    /** The last session is closed; a waiting export may write the outing's file. */
    fun releaseOuting() {
        outingClosing = false
    }

    /** Only sessions predating this repository can be orphans. Never trust a stale UI snapshot. */
    private suspend fun recover(active: String?) {
        if (!recovered) {
            dao.closeDanglingSessions(active.orEmpty())
            recovered = true
        }
    }

    suspend fun startSession(mode: String, now: Long = System.currentTimeMillis()): String = lifecycle.withLock {
        recover(null)
        val id = UUID.randomUUID().toString()
        dao.insertSession(SessionEntity(id = id, mode = mode, startedAt = now))
        id
    }

    suspend fun endSession(id: String, now: Long = System.currentTimeMillis()) =
        dao.endSession(id, now)

    /** Scans without any cell are recorded too: they show coverage gaps (vs. a frozen app). */
    suspend fun record(
        sessionId: String,
        snapshot: RadioSnapshot,
        motion: MotionReading,
        pressure: Float?,
        estimate: Estimate? = null,
        gps: GpsFix? = null,
        diagnostic: EventEntity? = null,
    ) {
        val scan = ScanEntity(
            sessionId = sessionId,
            t = snapshot.timeMillis,
            motion = motion.state.name,
            motionLevel = motion.level,
            pressure = pressure,
            estStationId = estimate?.stationId,
            estProbability = estimate?.probability?.toFloat()
                ?.takeIf { estimate.stationId != null },
            estLineId = estimate?.lineId,
            gpsLat = gps?.lat,
            gpsLon = gps?.lon,
            gpsAccuracy = gps?.accuracyM,
            gpsSpeed = gps?.speedMps,
            gpsAgeMs = gps?.let { (snapshot.timeMillis - it.timeMillis).coerceAtLeast(0) },
        )
        val cells = snapshot.cells.map {
            ScanCellEntity(
                scanId = 0, slot = it.slot, mcc = it.mcc, mnc = it.mnc, rat = it.rat.name,
                registered = it.registered, areaCode = it.areaCode, cid = it.cid, pci = it.pci,
                arfcn = it.arfcn, rsrp = it.rsrp, rsrq = it.rsrq,
            )
        }
        dao.insertScanWithCells(scan, cells, diagnostic)
    }

    suspend fun event(
        sessionId: String, type: String, stationId: Int? = null, lineId: String? = null,
        value: Double? = null, detail: String? = null, now: Long = System.currentTimeMillis(),
    ) = dao.insertEvent(
        EventEntity(
            sessionId = sessionId, t = now, type = type, stationId = stationId,
            lineId = lineId, value = value, detail = detail
        )
    )

    /** [cells] were heard at BRT [stationId] while the GPS placed the phone there. */
    suspend fun learnCells(
        stationId: Int,
        cells: List<ServingKey>,
        now: Long = System.currentTimeMillis()
    ) =
        cells.forEach { dao.learnCell(it.mcc, it.mnc, it.rat.name, it.cid, stationId, now) }

    suspend fun learnStation(stationId: Int, fix: GpsFix, now: Long = System.currentTimeMillis()) =
        dao.learnStation(stationId, fix.lat, fix.lon, now)

    /** cell -> station -> times heard there. */
    suspend fun forgetLearnedCells() = dao.forgetLearnedCells()

    suspend fun learnedCells(): Map<ServingKey, Map<Int, Int>> = dao.learnedCells()
        .mapNotNull { e ->
            Rat.entries.firstOrNull { it.name == e.rat }
                ?.let { ServingKey(e.mcc, e.mnc, it, e.cid) to e }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, rows) -> rows.associate { it.stationId to it.samples } }

    suspend fun learnedStations(): Map<Int, Pair<Double, Double>> =
        dao.learnedStations().associate { it.stationId to (it.lat to it.lon) }

    suspend fun mark(
        sessionId: String,
        stationId: Int,
        kind: String,
        lineId: String?,
        now: Long = System.currentTimeMillis()
    ) =
        dao.insertMark(
            MarkEntity(
                sessionId = sessionId,
                t = now,
                stationId = stationId,
                kind = kind,
                lineId = lineId
            )
        )

    /**
     * Writes all finished, not yet exported sessions to [dir] and flags them as exported.
     * While the outing is still running ([outingOpen]) or a session is still open, nothing is written:
     * trip and survey pieces of the same outing then leave together in one file.
     * Returns null when there is nothing to export.
     */
    suspend fun export(
        dir: File,
        deviceId: String,
        appVersion: String,
        referenceDataVersion: String?,
        activeSessionId: String?,
        stationName: (Int) -> String? = { null },
        lineName: (String) -> String? = { null },
        outingOpen: Boolean = false,
    ): File? =
        withContext(Dispatchers.IO) {
            lifecycle.withLock {
                if (!OutingExport.mayWrite(outingOpen, openSessions = 0, outingClosing)) return@withLock null
                recover(activeSessionId)
                if (!OutingExport.mayWrite(outingOpen, dao.openSessionCount(), outingClosing)) return@withLock null
                val eligible = dao.sessionsToExport().filterNot { it.id == activeSessionId }
                if (eligible.isEmpty()) return@withLock null
                check(dir.isDirectory || dir.mkdirs())
                dir.listFiles { f -> f.name.startsWith("recording-") && f.extension == "part" }
                    ?.forEach { java.nio.file.Files.deleteIfExists(it.toPath()) }
                val now = System.currentTimeMillis()
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
                val pending = eligible.firstNotNullOfOrNull { it.exportFile }
                val sessions = eligible.filter { it.exportFile == pending }.take(MAX_SESSIONS)
                val name = pending ?: RecordingWriter.name(deviceId, stamp)
                val file = File(dir, name)
                if (pending == null) {
                    check(!file.exists())
                    check(dao.claim(sessions.map { it.id }, name) == sessions.size)
                }
                // Crash after publication but before Room acknowledged it: reuse the same artifact.
                if (!file.exists()) writeExport(file, now, appVersion, referenceDataVersion, deviceId,
                    sessions, stationName, lineName)
                dao.markExported(name, now)
                file
            }
        }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun writeExport(
        file: File, now: Long, appVersion: String, referenceDataVersion: String?, deviceId: String,
        sessions: List<SessionEntity>, stationName: (Int) -> String?, lineName: (String) -> String?,
    ) {
        val doc = ExportDoc(
            exportedAt = now,
            appVersion = appVersion,
            referenceDataVersion = referenceDataVersion,
            device = ExportDevice(
                deviceId,
                "${Build.MANUFACTURER} ${Build.MODEL}",
                Build.VERSION.SDK_INT
            ),
            sessions = sessions.map { exportSession(it, stationName, lineName) },
        )
        val context = currentCoroutineContext()
        RecordingWriter.write(file) {
            json.encodeToStream(ExportDoc.serializer(), doc, it)
            context.ensureActive()
        }
    }

    suspend fun delivered(name: String) = dao.delivered(name, System.currentTimeMillis())

    suspend fun deleteExported(): Int = dao.deleteExported()

    private suspend fun exportSession(
        session: SessionEntity,
        stationName: (Int) -> String?,
        lineName: (String) -> String?
    ): ExportSession {
        val cellsByScan = dao.cellsOf(session.id).groupBy { it.scanId }
        return ExportSession(
            id = session.id,
            mode = session.mode,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            scans = dao.scansOf(session.id).map { scan ->
                ExportScan(
                    t = scan.t,
                    motion = scan.motion,
                    motionLevel = scan.motionLevel,
                    pressure = scan.pressure,
                    cells = cellsByScan[scan.id].orEmpty().map {
                        ExportCell(
                            it.slot, it.mcc, it.mnc, it.rat, it.registered, it.areaCode, it.cid,
                            it.pci, it.arfcn, it.rsrp, it.rsrq
                        )
                    },
                    estStationId = scan.estStationId,
                    estProbability = scan.estProbability,
                    estLineId = scan.estLineId,
                    estStationName = scan.estStationId?.let(stationName),
                    estLineName = scan.estLineId?.let(lineName),
                    gps = if (scan.gpsLat != null && scan.gpsLon != null && scan.gpsAccuracy != null)
                        ExportGps(
                            scan.gpsLat,
                            scan.gpsLon,
                            scan.gpsAccuracy,
                            scan.gpsSpeed,
                            scan.gpsAgeMs
                        ) else null,
                )
            },
            marks = dao.marksOf(session.id).map {
                ExportMark(
                    it.t,
                    it.stationId,
                    it.kind,
                    it.lineId,
                    stationName(it.stationId),
                    it.lineId?.let(lineName)
                )
            },
            events = dao.eventsOf(session.id).map {
                ExportEvent(
                    it.t,
                    it.type,
                    it.stationId,
                    it.lineId,
                    it.value,
                    it.detail,
                    it.stationId?.let(stationName),
                    it.lineId?.let(lineName)
                )
            },
        )
    }

    private companion object {
        val json = Json { explicitNulls = false; encodeDefaults = true }

        const val MAX_SESSIONS = 100
    }

    /** Survey marks recorded on this phone (the competition's "data" points). */
    suspend fun markCount(): Int = dao.markCount()

    /** The trips recorded so far and those among them that reached their destination. */
    suspend fun recordedRides(): Pair<List<RecordedArrival>, Set<String>> =
        dao.recordedArrivals() to dao.sessionsThatArrived().toSet()
}
