package ir.metromax.data.outbox

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import ir.metromax.data.crypto.EncryptedDatabases.encrypted

/** Kinds of [OutboxEntity]; each has its server function (see SyncWorker). */
object OutboxType {
    const val RIDE = "ride"

    /** A claimed mission or a right quiz answer (online/PointsOutbox). */
    const val POINTS = "points"
}

/**
 * What waits to be sent to the server (docs/DATABASE_DESIGN.md §11). The id is made on the phone, so sending one
 * twice is harmless (the server keeps it once); a row leaves only when the server has answered for it.
 */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val id: String,
    val type: String,
    /** The JSON the server function takes for one item. */
    val payload: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
)

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(item: OutboxEntity)

    /** The oldest items still worth sending: one the server failed [maxAttempts] times is kept but parked. */
    @Query("SELECT * FROM outbox WHERE type = :type AND attempts < :maxAttempts ORDER BY created_at LIMIT :limit")
    suspend fun next(type: String, limit: Int, maxAttempts: Int): List<OutboxEntity>
    @Query("DELETE FROM outbox WHERE id IN (:ids)")
    suspend fun remove(ids: List<String>)
    @Query("UPDATE outbox SET attempts = attempts + 1, last_error = :error WHERE id IN (:ids)")
    suspend fun failed(ids: List<String>, error: String)
    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int
}

@Database(entities = [OutboxEntity::class], version = 1, exportSchema = true)
abstract class OutboxDatabase : RoomDatabase() {
    abstract fun dao(): OutboxDao

    companion object {
        fun open(context: Context): OutboxDatabase =
            Room.databaseBuilder(context, OutboxDatabase::class.java, "outbox.db")
                .encrypted(context).build()
    }
}
