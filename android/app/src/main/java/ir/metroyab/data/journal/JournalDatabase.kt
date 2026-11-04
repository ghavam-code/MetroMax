package ir.metroyab.data.journal

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class JournalStats(
    val sessions: Int,
    val unexportedSessions: Int,
    val scans: Int,
    val marks: Int,
)

@Dao
interface JournalDao {
    @Insert suspend fun insertSession(session: SessionEntity)
    @Insert suspend fun insertScan(scan: ScanEntity): Long
    @Insert suspend fun insertCells(cells: List<ScanCellEntity>)
    @Insert suspend fun insertMark(mark: MarkEntity)
    @Insert suspend fun insertEvent(event: EventEntity)

    // --- Competition stats (exported sessions deleted from the phone no longer count) ---
    @Query("SELECT COUNT(*) FROM (SELECT session_id FROM event WHERE type = 'arrived' GROUP BY session_id HAVING COUNT(DISTINCT station_id) >= 2)")
    suspend fun tripCount(): Int
    @Query("SELECT COUNT(*) FROM event WHERE type = 'arrived'") suspend fun arrivalCount(): Int
    @Query("SELECT COUNT(DISTINCT station_id) FROM event WHERE type = 'arrived'") suspend fun distinctStationCount(): Int
    @Query("SELECT COUNT(*) FROM mark") suspend fun markCount(): Int
    @Query("SELECT COUNT(*) FROM event WHERE type = 'note'") suspend fun noteCount(): Int

    @Query("SELECT * FROM event WHERE session_id = :sessionId ORDER BY t, id")
    suspend fun eventsOf(sessionId: String): List<EventEntity>

    @Transaction
    suspend fun insertScanWithCells(scan: ScanEntity, cells: List<ScanCellEntity>): Long {
        val id = insertScan(scan)
        insertCells(cells.map { it.copy(scanId = id) })
        return id
    }

    @Query("UPDATE session SET ended_at = :endedAt WHERE id = :id")
    suspend fun endSession(id: String, endedAt: Long)

    /** Sessions left open by a crash or a killed process. */
    @Query("UPDATE session SET ended_at = COALESCE((SELECT MAX(t) FROM scan WHERE session_id = session.id), started_at) WHERE ended_at IS NULL AND id != :exceptId")
    suspend fun closeDanglingSessions(exceptId: String)

    @Query("SELECT * FROM session WHERE ended_at IS NOT NULL AND exported_at IS NULL ORDER BY started_at")
    suspend fun sessionsToExport(): List<SessionEntity>

    @Query("SELECT * FROM scan WHERE session_id = :sessionId ORDER BY t")
    suspend fun scansOf(sessionId: String): List<ScanEntity>

    @Query("SELECT scan_cell.* FROM scan_cell JOIN scan ON scan.id = scan_cell.scan_id WHERE scan.session_id = :sessionId")
    suspend fun cellsOf(sessionId: String): List<ScanCellEntity>

    @Query("SELECT * FROM mark WHERE session_id = :sessionId ORDER BY t")
    suspend fun marksOf(sessionId: String): List<MarkEntity>

    @Query("UPDATE session SET exported_at = :at WHERE id IN (:ids)")
    suspend fun markExported(ids: List<String>, at: Long)

    @Query("DELETE FROM session WHERE exported_at IS NOT NULL")
    suspend fun deleteExported(): Int

    // --- Learned on BRT rides (GPS-placed); never exported nor deleted with the sessions ---

    @Query("""INSERT INTO learned_cell (mcc, mnc, rat, cid, station_id, samples, last_seen)
              VALUES (:mcc, :mnc, :rat, :cid, :stationId, 1, :now)
              ON CONFLICT (mcc, mnc, rat, cid, station_id) DO UPDATE SET samples = samples + 1, last_seen = :now""")
    suspend fun learnCell(mcc: String, mnc: String, rat: String, cid: Long, stationId: Int, now: Long)

    @Query("SELECT * FROM learned_cell") suspend fun learnedCells(): List<LearnedCellEntity>

    @Query("""INSERT INTO learned_station (station_id, lat, lon, samples, updated_at) VALUES (:stationId, :lat, :lon, 1, :now)
              ON CONFLICT (station_id) DO UPDATE SET
                  lat = (lat * samples + :lat) / (samples + 1), lon = (lon * samples + :lon) / (samples + 1),
                  samples = samples + 1, updated_at = :now""")
    suspend fun learnStation(stationId: Int, lat: Double, lon: Double, now: Long)

    @Query("SELECT * FROM learned_station") suspend fun learnedStations(): List<LearnedStationEntity>

    @Query("""SELECT (SELECT COUNT(*) FROM session) AS sessions,
                     (SELECT COUNT(*) FROM session WHERE exported_at IS NULL) AS unexportedSessions,
                     (SELECT COUNT(*) FROM scan) AS scans,
                     (SELECT COUNT(*) FROM mark) AS marks""")
    fun stats(): Flow<JournalStats>
}

@Database(
    entities = [SessionEntity::class, ScanEntity::class, ScanCellEntity::class, MarkEntity::class, EventEntity::class,
        LearnedCellEntity::class, LearnedStationEntity::class],
    version = 4,
    exportSchema = true,
    // The journal holds the user's unsent recordings: always migrate, never wipe.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        fun open(context: Context): JournalDatabase =
            Room.databaseBuilder(context, JournalDatabase::class.java, "journal.db").build()
    }
}
