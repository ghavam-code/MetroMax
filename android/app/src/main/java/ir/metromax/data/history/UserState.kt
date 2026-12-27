package ir.metromax.data.history

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/*
 * The rest of the person's own data, beside the rides in the same (encrypted) database: the design's user.db
 * (docs/DATABASE_DESIGN.md §11). Formerly two small DataStore files; taken over once by [UserStateImport].
 */

/** A saved trip; each end is a station or a point. */
@Entity(tableName = "favourite_trip")
data class FavouriteTripEntity(
    @PrimaryKey val id: Long,
    val city: String,
    val name: String,
    @ColumnInfo(name = "origin_name") val originName: String?,
    @ColumnInfo(name = "origin_lat") val originLat: Double?,
    @ColumnInfo(name = "origin_lon") val originLon: Double?,
    @ColumnInfo(name = "origin_station") val originStation: Int?,
    @ColumnInfo(name = "destination_name") val destinationName: String,
    @ColumnInfo(name = "destination_lat") val destinationLat: Double,
    @ColumnInfo(name = "destination_lon") val destinationLon: Double,
    @ColumnInfo(name = "destination_station") val destinationStation: Int?,
    @ColumnInfo(name = "origin_kind") val originKind: String? = null,
    @ColumnInfo(name = "destination_kind") val destinationKind: String? = null,
)

/** One mission's progress in its current period. */
@Entity(tableName = "mission_progress")
data class MissionProgressEntity(
    @PrimaryKey @ColumnInfo(name = "mission_id") val missionId: String,
    @ColumnInfo(name = "period_key") val periodKey: String,
    val count: Int,
    val claimed: Boolean,
)

/** An event already counted for the missions (never counted twice); [position] keeps their order. */
@Entity(tableName = "mission_seen")
data class MissionSeenEntity(
    @PrimaryKey val position: Int,
    @ColumnInfo(name = "event_id") val eventId: String
)

@Dao
interface UserStateDao {
    @Query("SELECT * FROM favourite_trip ORDER BY id")
    fun favourites(): Flow<List<FavouriteTripEntity>>
    @Query("SELECT * FROM favourite_trip ORDER BY id")
    suspend fun favouritesNow(): List<FavouriteTripEntity>
    @Query("DELETE FROM favourite_trip")
    suspend fun clearFavourites()
    @Insert
    suspend fun addFavourites(rows: List<FavouriteTripEntity>)

    @Transaction
    suspend fun replaceFavourites(rows: List<FavouriteTripEntity>) {
        clearFavourites()
        addFavourites(rows)
    }

    @Query("SELECT * FROM mission_progress")
    fun progress(): Flow<List<MissionProgressEntity>>
    @Query("SELECT * FROM mission_seen ORDER BY position")
    fun seen(): Flow<List<MissionSeenEntity>>
    @Query("SELECT * FROM mission_progress")
    suspend fun progressNow(): List<MissionProgressEntity>
    @Query("SELECT * FROM mission_seen ORDER BY position")
    suspend fun seenNow(): List<MissionSeenEntity>
    @Query("DELETE FROM mission_progress")
    suspend fun clearProgress()
    @Query("DELETE FROM mission_seen")
    suspend fun clearSeen()
    @Insert
    suspend fun addProgress(rows: List<MissionProgressEntity>)
    @Insert
    suspend fun addSeen(rows: List<MissionSeenEntity>)

    @Transaction
    suspend fun replaceMissions(
        progress: List<MissionProgressEntity>,
        seen: List<MissionSeenEntity>
    ) {
        clearProgress()
        clearSeen()
        addProgress(progress)
        addSeen(seen)
    }
}
