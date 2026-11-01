package ir.metroyab.data.journal

import android.os.Build
import ir.metroyab.model.MotionReading
import ir.metroyab.model.RadioSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class JournalRepository(private val dao: JournalDao) {

    val stats: Flow<JournalStats> = dao.stats()

    suspend fun startSession(mode: String, now: Long = System.currentTimeMillis()): String {
        val id = UUID.randomUUID().toString()
        dao.closeDanglingSessions(exceptId = id)
        dao.insertSession(SessionEntity(id = id, mode = mode, startedAt = now))
        return id
    }

    suspend fun endSession(id: String, now: Long = System.currentTimeMillis()) = dao.endSession(id, now)

    suspend fun record(sessionId: String, snapshot: RadioSnapshot, motion: MotionReading, pressure: Float?) {
        if (snapshot.cells.isEmpty()) return
        val scan = ScanEntity(
            sessionId = sessionId, t = snapshot.timeMillis, motion = motion.state.name,
            motionLevel = motion.level, pressure = pressure,
        )
        val cells = snapshot.cells.map {
            ScanCellEntity(
                scanId = 0, slot = it.slot, mcc = it.mcc, mnc = it.mnc, rat = it.rat.name,
                registered = it.registered, areaCode = it.areaCode, cid = it.cid, pci = it.pci,
                arfcn = it.arfcn, rsrp = it.rsrp, rsrq = it.rsrq,
            )
        }
        dao.insertScanWithCells(scan, cells)
    }

    suspend fun mark(sessionId: String, stationId: Int, kind: String, now: Long = System.currentTimeMillis()) =
        dao.insertMark(MarkEntity(sessionId = sessionId, t = now, stationId = stationId, kind = kind))

    /**
     * Writes all finished, not yet exported sessions to [dir] and flags them as exported.
     * The session still being recorded ([activeSessionId]) is left for a later export.
     * Returns null when there is nothing to export.
     */
    suspend fun export(
        dir: File, deviceId: String, appVersion: String, referenceDataVersion: String?, activeSessionId: String?,
    ): File? =
        withContext(Dispatchers.IO) {
            // A survey cut short by a killed process has no end time yet; close it so it is exported.
            dao.closeDanglingSessions(exceptId = activeSessionId.orEmpty())
            val sessions = dao.sessionsToExport()
            if (sessions.isEmpty()) return@withContext null
            val now = System.currentTimeMillis()
            val doc = ExportDoc(
                exportedAt = now,
                appVersion = appVersion,
                referenceDataVersion = referenceDataVersion,
                device = ExportDevice(deviceId, "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.SDK_INT),
                sessions = sessions.map { exportSession(it) },
            )
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
            val file = File(dir, "metroyab-${deviceId.take(8)}-$stamp.json")
            file.writeText(json.encodeToString(ExportDoc.serializer(), doc))
            dao.markExported(sessions.map { it.id }, now)
            file
        }

    suspend fun deleteExported(): Int = dao.deleteExported()

    private suspend fun exportSession(session: SessionEntity): ExportSession {
        val cellsByScan = dao.cellsOf(session.id).groupBy { it.scanId }
        return ExportSession(
            id = session.id,
            mode = session.mode,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            scans = dao.scansOf(session.id).map { scan ->
                ExportScan(
                    t = scan.t, motion = scan.motion, motionLevel = scan.motionLevel, pressure = scan.pressure,
                    cells = cellsByScan[scan.id].orEmpty().map {
                        ExportCell(it.slot, it.mcc, it.mnc, it.rat, it.registered, it.areaCode, it.cid,
                            it.pci, it.arfcn, it.rsrp, it.rsrq)
                    },
                )
            },
            marks = dao.marksOf(session.id).map { ExportMark(it.t, it.stationId, it.kind) },
        )
    }

    private companion object {
        val json = Json { explicitNulls = false; encodeDefaults = true }
    }
}
