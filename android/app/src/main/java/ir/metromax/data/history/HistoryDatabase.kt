package ir.metromax.data.history

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import ir.metromax.data.crypto.EncryptedDatabases.encrypted

/*
 * The person's own rides, kept on this phone for good: never exported, sent or cleared with the recordings
 * (the journal is for collecting data and is emptied once sent).
 */

@Entity(tableName = "ride")
data class RideEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "origin_id") val originId: Int? = null,
    @ColumnInfo(name = "destination_id") val destinationId: Int? = null,
    val reached: Boolean = false,
    @ColumnInfo(name = "by_bus") val byBus: Boolean = false,
)

@Entity(
    tableName = "visit",
    foreignKeys = [ForeignKey(
        RideEntity::class,
        ["id"],
        ["ride_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("ride_id"), Index("station_id")],
)
data class VisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "ride_id") val rideId: String,
    val t: Long,
    @ColumnInfo(name = "station_id") val stationId: Int,
    @ColumnInfo(name = "line_id") val lineId: String? = null,
)

/** A line all of whose stations were ridden to: the badge stays even if the line grows later. */
@Entity(tableName = "line_badge")
data class LineBadgeEntity(
    @PrimaryKey @ColumnInfo(name = "line_id") val lineId: String,
    @ColumnInfo(name = "earned_at") val earnedAt: Long,
)

@Dao
interface HistoryDao {
    /** -1 when the ride is already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRide(ride: RideEntity): Long
    @Insert
    suspend fun insertVisit(visit: VisitEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBadge(badge: LineBadgeEntity)

    @Query("UPDATE ride SET destination_id = :destinationId, origin_id = COALESCE(origin_id, :originId) WHERE id = :id")
    suspend fun plan(id: String, originId: Int?, destinationId: Int)

    @Query("UPDATE ride SET reached = 1 WHERE id = :id")
    suspend fun reached(id: String)

    @Query("SELECT * FROM ride ORDER BY started_at")
    suspend fun rides(): List<RideEntity>
    @Query("SELECT * FROM ride WHERE id = :id")
    suspend fun ride(id: String): RideEntity?
    @Query("SELECT * FROM visit WHERE ride_id = :rideId ORDER BY t, id")
    suspend fun visitsOf(rideId: String): List<VisitEntity>
    @Query("SELECT * FROM visit ORDER BY t, id")
    suspend fun visits(): List<VisitEntity>
    @Query("SELECT DISTINCT station_id FROM visit")
    suspend fun visitedStations(): List<Int>
    @Query("SELECT COUNT(*) FROM visit")
    suspend fun visitCount(): Int

    /** Rides that reached two stations or more. */
    @Query("SELECT COUNT(*) FROM (SELECT ride_id FROM visit GROUP BY ride_id HAVING COUNT(DISTINCT station_id) >= 2)")
    suspend fun tripCount(): Int

    @Query("SELECT * FROM line_badge")
    suspend fun badges(): List<LineBadgeEntity>

    @Query("DELETE FROM ride")
    suspend fun deleteRides()
    @Query("DELETE FROM line_badge")
    suspend fun deleteBadges()

    @Transaction
    suspend fun deleteAll() {
        // The visits go with their rides (cascade).
        deleteRides()
        deleteBadges()
    }

    @Transaction
    suspend fun takeOver(rides: List<RideEntity>, visits: List<VisitEntity>) {
        // Only the rides not already there bring their visits: done twice, nothing is doubled.
        val added = rides.filter { insertRide(it) != -1L }.mapTo(HashSet()) { it.id }
        visits.filter { it.rideId in added }.forEach { insertVisit(it) }
    }
}

@Database(
    entities = [RideEntity::class, VisitEntity::class, LineBadgeEntity::class, FavouriteTripEntity::class, MissionProgressEntity::class,
        MissionSeenEntity::class],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class HistoryDatabase : RoomDatabase() {
    abstract fun dao(): HistoryDao
    abstract fun userState(): UserStateDao

    companion object {
        // The person's own data (the design's user.db): a later version must always migrate, never wipe. Encrypted.
        fun open(context: Context): HistoryDatabase =
            Room.databaseBuilder(context, HistoryDatabase::class.java, "history.db")
                .encrypted(context).build()
    }
}
