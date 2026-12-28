package ir.metromax.data.reference

import android.content.Context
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
    version = 12,
    exportSchema = true,
)
abstract class ReferenceDatabase : RoomDatabase() {
    abstract fun dao(): ReferenceDao

    companion object {
        private const val LEGACY_NAME = "metro_reference.db"
        private const val PREFS = "reference_db"
        private const val INSTALLED = "installed_data_version"
        private const val ACTIVE = "encrypted_filename"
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

        /** Upgrades can use their existing database offline; a missing reference requires activation. */
        fun available(context: Context): Boolean {
            if (BuildConfig.DEBUG) return true
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(ACTIVE, LEGACY_NAME)!!
            val version = installedVersion(context) ?: return false
            return context.getDatabasePath(name).isFile && OfflineSet.ready(context, version)
        }

        /** Old downloads were replaceable cleartext copies. Only retire them after the live database is readable. */
        internal fun retireOldDownloads(context: Context) {
            val directory = java.io.File(context.filesDir, "reference_update")
            directory.listFiles()
                ?.filter { it.name == "metro-staged.db" || it.name.matches(Regex("metro-[0-9]+\\.db\\.part")) }
                ?.forEach { file -> java.nio.file.Files.deleteIfExists(file.toPath()) }
            if (BuildConfig.DEBUG) return
            val active = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE, null) ?: return
            context.databaseList()
                .filter { it.startsWith("reference-") && it.endsWith(".db") && it != active }
                .forEach { context.deleteDatabase(it) }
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
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(ACTIVE, LEGACY_NAME)!!
            check(available(context)) { "Reference activation required" }
            return encryptedRoom(context, name)
        }

        internal fun encryptedRoom(context: Context, name: String): ReferenceDatabase =
            Room.databaseBuilder(context, ReferenceDatabase::class.java, name)
                .setJournalMode(JournalMode.TRUNCATE).encrypted(context).build()

        /** Publishes a fully closed and validated database in one preferences transaction. */
        internal fun activate(context: Context, name: String, version: Long) {
            check(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(ACTIVE, name).putString(INSTALLED, version.toString()).commit()
            )
        }
    }
}
