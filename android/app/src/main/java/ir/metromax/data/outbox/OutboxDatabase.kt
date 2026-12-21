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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    val owner: Long? = null,
    @ColumnInfo(defaultValue = "0") val due: Long = 0,
    val rejectedAt: Long? = null,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
)

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(item: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE owner=:owner AND type=:type AND rejectedAt IS NULL AND due<=:now ORDER BY due,created_at,id LIMIT :limit")
    suspend fun next(owner: Long, type: String, now: Long, limit: Int): List<OutboxEntity>

    @Query("DELETE FROM outbox WHERE owner=:owner AND id IN (:ids) AND rejectedAt IS NULL")
    suspend fun remove(owner: Long, ids: List<String>)

    @Query("UPDATE outbox SET attempts=attempts+1, due=:due, last_error=:error WHERE id=:id AND owner=:owner AND rejectedAt IS NULL")
    suspend fun defer(owner: Long, id: String, due: Long, error: String)

    @Query("UPDATE outbox SET rejectedAt=:now, last_error=:reason WHERE id=:id AND owner=:owner AND rejectedAt IS NULL")
    suspend fun reject(owner: Long, id: String, reason: String, now: Long)

    @Query("UPDATE outbox SET owner=:owner WHERE owner=0")
    suspend fun bindFirstGuest(owner: Long)

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int

    @Query("SELECT id FROM outbox WHERE owner=:owner AND type=:type AND rejectedAt IS NULL")
    suspend fun ids(owner: Long, type: String): List<String>
}

@Database(entities = [OutboxEntity::class], version = 2, exportSchema = true)
abstract class OutboxDatabase : RoomDatabase() {
    abstract fun dao(): OutboxDao

    companion object {
        /** Legacy payloads have no provable passenger. Keep them encrypted and unassigned. */
        val migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE outbox ADD COLUMN owner INTEGER")
                db.execSQL("ALTER TABLE outbox ADD COLUMN due INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE outbox ADD COLUMN rejectedAt INTEGER")
            }
        }

        fun open(context: Context): OutboxDatabase =
            Room.databaseBuilder(context, OutboxDatabase::class.java, "outbox.db")
                .addMigrations(migration).encrypted(context).build()
    }
}
