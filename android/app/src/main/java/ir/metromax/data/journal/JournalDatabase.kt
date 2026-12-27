package ir.metromax.data.journal

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import ir.metromax.data.crypto.EncryptedDatabases.encrypted
import kotlinx.coroutines.flow.Flow

data class JournalStats(
    val sessions: Int,
    val unexportedSessions: Int,
    val scans: Int,
    val marks: Int,
)

data class RecordedArrival(
    val sessionId: String,
    val t: Long,
    val stationId: Int,
    val lineId: String?
)

@Dao
interface JournalDao {
    @Insert
    suspend fun insertSession(session: SessionEntity)
    @Insert
    suspend fun insertScan(scan: ScanEntity): Long
    @Insert
    suspend fun insertCells(cells: List<ScanCellEntity>)
    @Insert
    suspend fun insertMark(mark: MarkEntity)
    @Insert
    suspend fun insertEvent(event: EventEntity)

    // --- Competition stats (rides and stations are counted from the history, see data/history) ---
    @Query("SELECT COUNT(*) FROM mark")
    suspend fun markCount(): Int
    @Query("SELECT COUNT(*) FROM event WHERE type = 'note'")
    suspend fun noteCount(): Int

    @Query("SELECT * FROM event WHERE session_id = :sessionId ORDER BY t, id")
    suspend fun eventsOf(sessionId: String): List<EventEntity>

    /**
     * The stations the app itself announced while recording (for the history's one-time import). Whatever the session's
     * mode: arrivals are logged only with tracking on, and a ride with data collection on is a "survey" session.
     */
    @Query(
        """SELECT e.session_id AS sessionId, e.t AS t, e.station_id AS stationId, e.line_id AS lineId FROM event e
              WHERE e.type = 'arrived' AND e.station_id IS NOT NULL
                AND COALESCE(e.detail, '') NOT LIKE '%by_user=true%' AND COALESCE(e.detail, '') NOT LIKE '%stops=false%'
              ORDER BY e.session_id, e.t, e.id"""
    )
    suspend fun recordedArrivals(): List<RecordedArrival>

    @Query("SELECT DISTINCT session_id FROM event WHERE type = 'destination'")
    suspend fun sessionsThatArrived(): List<String>

    @Transaction
    suspend fun insertScanWithCells(scan: ScanEntity, cells: List<ScanCellEntity>, diagnostic: EventEntity?): Long {
        val id = insertScan(scan)
        insertCells(cells.map { it.copy(scanId = id) })
        // A crash cannot leave street radio without its training exclusion.
        if (diagnostic != null) insertEvent(diagnostic)
        return id
    }

    @Query("UPDATE session SET ended_at = :endedAt WHERE id = :id")
    suspend fun endSession(id: String, endedAt: Long)

    /** Sessions left open by a crash or a killed process. */
    @Query("UPDATE session SET ended_at = COALESCE((SELECT MAX(t) FROM scan WHERE session_id = session.id), started_at) WHERE ended_at IS NULL AND id != :exceptId")
    suspend fun closeDanglingSessions(exceptId: String)

    @Query("SELECT * FROM session WHERE ended_at IS NOT NULL AND exported_at IS NULL ORDER BY started_at")
    suspend fun sessionsToExport(): List<SessionEntity>

    /** Sessions still receiving scans; a file waits until this is zero. */
    @Query("SELECT COUNT(*) FROM session WHERE ended_at IS NULL")
    suspend fun openSessionCount(): Int

    @Query("SELECT * FROM scan WHERE session_id = :sessionId ORDER BY t")
    suspend fun scansOf(sessionId: String): List<ScanEntity>

    @Query("SELECT scan_cell.* FROM scan_cell JOIN scan ON scan.id = scan_cell.scan_id WHERE scan.session_id = :sessionId")
    suspend fun cellsOf(sessionId: String): List<ScanCellEntity>

    @Query("SELECT * FROM mark WHERE session_id = :sessionId ORDER BY t")
    suspend fun marksOf(sessionId: String): List<MarkEntity>

    @Query("UPDATE session SET exportFile=:name WHERE id IN (:ids) AND ended_at IS NOT NULL AND exportFile IS NULL")
    suspend fun claim(ids: List<String>, name: String): Int

    @Query("UPDATE session SET exported_at=:at WHERE exportFile=:name AND ended_at IS NOT NULL")
    suspend fun markExported(name: String, at: Long)

    @Query("UPDATE session SET deliveredAt=:at WHERE exportFile=:name AND exported_at IS NOT NULL")
    suspend fun delivered(name: String, at: Long)

    @Query("DELETE FROM session WHERE ended_at IS NOT NULL AND exported_at IS NOT NULL AND deliveredAt IS NOT NULL")
    suspend fun deleteExported(): Int

    // --- Learned on BRT rides (GPS-placed); never exported nor deleted with the sessions ---

    @Query(
        """INSERT INTO learned_cell (mcc, mnc, rat, cid, station_id, samples, last_seen)
              VALUES (:mcc, :mnc, :rat, :cid, :stationId, 1, :now)
              ON CONFLICT (mcc, mnc, rat, cid, station_id) DO UPDATE SET samples = samples + 1, last_seen = :now"""
    )
    suspend fun learnCell(
        mcc: String,
        mnc: String,
        rat: String,
        cid: Long,
        stationId: Int,
        now: Long
    )

    @Query("SELECT * FROM learned_cell")
    suspend fun learnedCells(): List<LearnedCellEntity>

    /** Nothing is learned from BRT rides any more (owner, Dec 2026: it would spoil the metro's cells); old rows go. */
    @Query("DELETE FROM learned_cell")
    suspend fun forgetLearnedCells()

    @Query(
        """INSERT INTO learned_station (station_id, lat, lon, samples, updated_at) VALUES (:stationId, :lat, :lon, 1, :now)
              ON CONFLICT (station_id) DO UPDATE SET
                  lat = (lat * samples + :lat) / (samples + 1), lon = (lon * samples + :lon) / (samples + 1),
                  samples = samples + 1, updated_at = :now"""
    )
    suspend fun learnStation(stationId: Int, lat: Double, lon: Double, now: Long)

    @Query("SELECT * FROM learned_station")
    suspend fun learnedStations(): List<LearnedStationEntity>

    @Query(
        """SELECT (SELECT COUNT(*) FROM session) AS sessions,
                     (SELECT COUNT(*) FROM session WHERE exported_at IS NULL) AS unexportedSessions,
                     (SELECT COUNT(*) FROM scan) AS scans,
                     (SELECT COUNT(*) FROM mark) AS marks"""
    )
    fun stats(): Flow<JournalStats>
}

@Database(
    entities = [SessionEntity::class, ScanEntity::class, ScanCellEntity::class, MarkEntity::class, EventEntity::class,
        LearnedCellEntity::class, LearnedStationEntity::class],
    version = 5,
    exportSchema = true,
    // The journal holds the user's unsent recordings: always migrate, never wipe.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(
        from = 2,
        to = 3
    ), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        fun open(context: Context): JournalDatabase =
            Room.databaseBuilder(context, JournalDatabase::class.java, "journal.db")
                .encrypted(context).build()
    }
}
