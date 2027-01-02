package ir.metromax.data.reference

import android.content.Context
import ir.metromax.data.crypto.EncryptedDatabases
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import ir.metromax.BuildConfig
import ir.metromax.data.crypto.EncryptedDatabases.encrypted

@Dao
interface ReferenceDao {
    @Query("SELECT * FROM line ORDER BY ref")
    suspend fun lines(): List<LineEntity>
    @Query("SELECT * FROM station")
    suspend fun stations(): List<StationEntity>
    @Query("SELECT * FROM route")
    suspend fun routes(): List<RouteEntity>
    @Query("SELECT * FROM route_stop ORDER BY route_id, seq")
    suspend fun routeStops(): List<RouteStopEntity>
    @Query("SELECT * FROM cell_station")
    suspend fun cellStations(): List<CellStationEntity>
    @Query("SELECT * FROM neighbor_station")
    suspend fun neighborStations(): List<NeighborStationEntity>
    @Query("SELECT * FROM meta")
    suspend fun meta(): List<MetaEntity>
    @Query("SELECT * FROM track_bend ORDER BY line_id, station_a, station_b, seq")
    suspend fun trackBends(): List<TrackBendEntity>
    @Query("SELECT * FROM tt_pattern")
    suspend fun ttPatterns(): List<TtPatternEntity>
    @Query("SELECT * FROM tt_pattern_stop ORDER BY pattern_id, seq")
    suspend fun ttPatternStops(): List<TtPatternStopEntity>
    @Query("SELECT * FROM tt_trip ORDER BY pattern_id, start_s")
    suspend fun ttTrips(): List<TtTripEntity>
    @Query("SELECT * FROM line_time")
    suspend fun lineTimes(): List<LineTimeEntity>
    @Query("SELECT * FROM geo_track ORDER BY line_id, station_a, station_b, seq")
    suspend fun geoTracks(): List<GeoTrackEntity>
}

@Database(
    entities = [
        LineEntity::class, StationEntity::class, RouteEntity::class, RouteStopEntity::class,
        CellStationEntity::class, NeighborStationEntity::class, MetaEntity::class, TrackBendEntity::class,
        TtPatternEntity::class, TtPatternStopEntity::class, TtTripEntity::class, LineTimeEntity::class, GeoTrackEntity::class,
    ],
    version = ReferenceGeneration.SCHEMA,
    exportSchema = true,
)
abstract class ReferenceDatabase : RoomDatabase() {
    abstract fun dao(): ReferenceDao

    companion object {
        private const val LEGACY_NAME = "metro_reference.db"
        private const val PREFS = "reference_db"
        private const val INSTALLED = "installed_data_version"
        private const val ACTIVE = "encrypted_filename"
        private const val ACTIVE_SCHEMA = "active_schema"
        private const val ACTIVE_TIME = "active_modified"
        private const val PREVIOUS_TIME = "previous_modified"
        private const val PREVIOUS = "previous_filename"
        private const val PREVIOUS_VERSION = "previous_version"
        @Volatile private var reader: String? = null

        internal fun previousVersion(context: Context): Long? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREVIOUS_VERSION, null)?.toLongOrNull()
        private const val DEBUG_NAME = "reference-debug.db"
        private const val DEBUG_ASSET = "database/debug-reference.db"
        private const val TAG = "ReferenceDatabase"

        /**
         * Debug copies the bundled reference only on first open. Recopy when the APK's data_version
         * changes so new English names appear without wiping the person's other databases.
         */
        private fun refreshDebugReference(context: Context) {
            val dest = context.getDatabasePath(DEBUG_NAME)
            val bundled = bundledDataVersion(context) ?: return
            if (dest.isFile && fileDataVersion(dest) == bundled) return
            context.deleteDatabase(DEBUG_NAME)
        }

        private fun bundledDataVersion(context: Context): String? {
            val tmp = java.io.File(context.cacheDir, "debug-reference-check.db")
            return try {
                context.assets.open(DEBUG_ASSET).use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                fileDataVersion(tmp)
            } catch (e: Exception) {
                Log.w(TAG, "Could not read the bundled debug reference version", e)
                null
            } finally {
                tmp.delete()
            }
        }

        private fun fileDataVersion(file: java.io.File): String? = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT value FROM meta WHERE key='data_version'", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read reference data_version from ${file.name}", e)
            null
        }

        fun installedVersion(context: Context): Long? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(INSTALLED, null)
                ?.toLongOrNull()

        private var damaged: String? = null

        /** Check Room identity and a small set of encrypted pages before pinning assets to this process. */
        private fun readable(context: Context, name: String, version: Long): Boolean {
            val file = context.getDatabasePath(name)
            if (!file.isFile || file.length() == 0L) return false
            return try {
                val room = encryptedRoom(context, name)
                try {
                    val db = room.openHelper.readableDatabase
                    fun scalar(sql: String) = db.query(sql).use { cursor ->
                        check(cursor.moveToFirst())
                        cursor.getLong(0)
                    }
                    // Reference files are immutable after activation. Read all pages only on a changed timestamp.
                    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val stamp = if (prefs.getString(ACTIVE, null) == name) ACTIVE_TIME else PREVIOUS_TIME
                    val expected = prefs.getLong(stamp, 0)
                    if (expected > 0 && file.lastModified() != expected) {
                        db.query("PRAGMA quick_check").use { cursor ->
                            check(cursor.moveToFirst() && cursor.getString(0) == "ok" && !cursor.moveToNext())
                        }
                    }
                    scalar("SELECT value FROM meta WHERE key='data_version'") == version &&
                        scalar("PRAGMA page_count") * scalar("PRAGMA page_size") == file.length() &&
                        scalar("SELECT EXISTS(SELECT 1 FROM station)") == 1L
                } finally {
                    room.close()
                }
            } catch (e: Exception) {
                ir.metromax.monitoring.Monitor.report(ir.metromax.monitoring.ErrorCategory.REFERENCE_OPEN, e)
                Log.w(TAG, "Reference unavailable: " + e.javaClass.simpleName)
                false
            }
        }

        /** Upgrades can use their existing database offline; a missing reference requires activation. */
        @Synchronized
        fun available(context: Context): Boolean {
            if (BuildConfig.DEBUG || reader != null) return true
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            fun select(name: String?, version: Long?): Boolean {
                if (name == null || version == null || !readable(context, name, version)) return false
                if (!OfflineSet.ready(context, version)) return false
                reader = name
                return true
            }
            val active = prefs.getString(ACTIVE, LEGACY_NAME)
            if (select(active, installedVersion(context))) return true
            damaged = active
            return select(prefs.getString(PREVIOUS, null), previousVersion(context))
        }

        /** Request a repair even when the previous generation allowed an offline start. */
        @Synchronized
        internal fun needsRepair(context: Context): Boolean {
            if (BuildConfig.DEBUG) return false
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val active = prefs.getString(ACTIVE, LEGACY_NAME) ?: return true
            return active == damaged || !context.getDatabasePath(active).isFile ||
                !OfflineSet.complete(context, installedVersion(context) ?: return true)
        }

        /** Old downloads were replaceable cleartext copies. Only retire them after the live database is readable. */
        @Synchronized
        internal fun retireOldDownloads(context: Context) {
            val directory = java.io.File(context.filesDir, "reference_update")
            directory.listFiles()
                ?.filter { it.name == "metro-staged.db" || it.name.matches(Regex("metro-[0-9]+\\.db\\.part")) }
                ?.forEach { file -> java.nio.file.Files.deleteIfExists(file.toPath()) }
            if (BuildConfig.DEBUG) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val active = prefs.getString(ACTIVE, null) ?: return
            val keep = setOfNotNull(active, reader, prefs.getString(PREVIOUS, null))
            context.databaseList()
                .filter { it.startsWith("reference-") && it.endsWith(".db") && it !in keep }
                .forEach { EncryptedDatabases.discardReference(context, it) }
            installedVersion(context)?.let { OfflineSet.retain(context, it) }
        }

        fun open(context: Context): ReferenceDatabase {
            if (BuildConfig.DEBUG) {
                refreshDebugReference(context)
                return Room.databaseBuilder(
                    context,
                    ReferenceDatabase::class.java,
                    DEBUG_NAME
                )
                    .createFromAsset(DEBUG_ASSET)
                    .setJournalMode(JournalMode.TRUNCATE)
                    .build()
            }
            check(available(context)) { "Reference activation required" }
            return encryptedRoom(context, checkNotNull(reader))
        }

        internal fun encryptedRoom(context: Context, name: String): ReferenceDatabase =
            Room.databaseBuilder(context, ReferenceDatabase::class.java, name)
                .setJournalMode(JournalMode.TRUNCATE).encrypted(context).build()

        /** Publishes a fully closed and validated database in one preferences transaction. */
        @Synchronized
        internal fun activate(context: Context, name: String, version: Long) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val old = installedVersion(context)
            val edit = prefs.edit()
            if (!BuildConfig.DEBUG) {
                require(old == null || version >= old)
                check(OfflineSet.complete(context, version))
                if (!ReferenceGeneration.compatible(prefs.getInt(ACTIVE_SCHEMA, ReferenceGeneration.LEGACY))) {
                    // Retire only after the replacement is opened. A pinned reader still owns its files.
                    edit.remove(PREVIOUS).remove(PREVIOUS_VERSION).remove(PREVIOUS_TIME)
                } else if (old != null && old != version && prefs.getString(ACTIVE, LEGACY_NAME) != damaged &&
                    OfflineSet.complete(context, old)
                ) {
                    edit.putString(PREVIOUS, prefs.getString(ACTIVE, LEGACY_NAME))
                        .putString(PREVIOUS_VERSION, old.toString())
                        .putLong(PREVIOUS_TIME, prefs.getLong(ACTIVE_TIME, 0))
                }
            }
            edit.putInt(ACTIVE_SCHEMA, ReferenceGeneration.SCHEMA)
            edit.putLong(ACTIVE_TIME, context.getDatabasePath(name).lastModified())
            check(edit.putString(ACTIVE, name).putString(INSTALLED, version.toString()).commit())
        }
    }
}
