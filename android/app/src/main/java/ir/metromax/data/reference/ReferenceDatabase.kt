package ir.metromax.data.reference

import ir.metromax.online.ReferenceUpdates
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

@Dao
interface ReferenceDao {
    @Query("SELECT * FROM line ORDER BY ref") suspend fun lines(): List<LineEntity>
    @Query("SELECT * FROM station") suspend fun stations(): List<StationEntity>
    @Query("SELECT * FROM route") suspend fun routes(): List<RouteEntity>
    @Query("SELECT * FROM route_stop ORDER BY route_id, seq") suspend fun routeStops(): List<RouteStopEntity>
    @Query("SELECT * FROM cell_station") suspend fun cellStations(): List<CellStationEntity>
    @Query("SELECT * FROM neighbor_station") suspend fun neighborStations(): List<NeighborStationEntity>
    @Query("SELECT * FROM meta") suspend fun meta(): List<MetaEntity>
    @Query("SELECT * FROM track_bend ORDER BY line_id, station_a, station_b, seq") suspend fun trackBends(): List<TrackBendEntity>
    @Query("SELECT * FROM tt_pattern") suspend fun ttPatterns(): List<TtPatternEntity>
    @Query("SELECT * FROM tt_pattern_stop ORDER BY pattern_id, seq") suspend fun ttPatternStops(): List<TtPatternStopEntity>
    @Query("SELECT * FROM tt_trip ORDER BY pattern_id, start_s") suspend fun ttTrips(): List<TtTripEntity>
    @Query("SELECT * FROM line_time") suspend fun lineTimes(): List<LineTimeEntity>
    @Query("SELECT * FROM geo_track ORDER BY line_id, station_a, station_b, seq") suspend fun geoTracks(): List<GeoTrackEntity>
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
        private const val TAG = "ReferenceDatabase"
        private const val DB_NAME = "metro_reference.db"
        private const val ASSET_DB = "database/metro.db"
        private const val ASSET_META = "database/metro.meta.json"
        private const val PREFS = "reference_db"
        private const val KEY_INSTALLED = "installed_data_version"

        /** The data_version the phone runs on now (the APK's, or a newer signed bundle's). */
        fun installedVersion(context: Context): Long? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_INSTALLED, null)?.toLongOrNull()

        /**
         * Opens the reference DB. When the APK carries a newer data_version than the one installed, the old copy is
         * deleted so Room copies the new asset again; a newer signed bundle staged by ReferenceUpdates (already
         * checked) takes its place at this start.
         */
        fun open(context: Context): ReferenceDatabase {
            val assetVersion = readAssetDataVersion(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val installed = prefs.getString(KEY_INSTALLED, null)?.toLongOrNull()
            // Data versions only grow: a bundle newer than the APK's data stays until a newer APK or bundle.
            if (assetVersion != null && (installed == null || (assetVersion.toLongOrNull() ?: 0) > installed)) {
                context.deleteDatabase(DB_NAME)
                prefs.edit { putString(KEY_INSTALLED, assetVersion) }
                Log.i(TAG, "installing reference data version $assetVersion")
            }
            ReferenceUpdates.staged(context)?.let { (file, version) ->
                val now = prefs.getString(KEY_INSTALLED, null)?.toLongOrNull() ?: 0
                if (version > now) runCatching {
                    context.deleteDatabase(DB_NAME)
                    file.copyTo(context.getDatabasePath(DB_NAME).apply { parentFile?.mkdirs() }, overwrite = true)
                    prefs.edit { putString(KEY_INSTALLED, version.toString()) }
                    Log.i(TAG, "reference data $version from a signed bundle")
                }.onFailure { Log.e(TAG, "the staged bundle could not be put in place", it) }
                ReferenceUpdates.clearStaged(context)
            }
            val builder = Room.databaseBuilder(context, ReferenceDatabase::class.java, DB_NAME)
                .fallbackToDestructiveMigration(dropAllTables = true)
            if (assetVersion != null) builder.createFromAsset(ASSET_DB)
            else Log.w(TAG, "no $ASSET_DB in the APK - run `python -m metro_tools export-app`")
            return builder.build()
        }

        private fun readAssetDataVersion(context: Context): String? = try {
            context.assets.open(ASSET_META).bufferedReader().use { reader ->
                Json.parseToJsonElement(reader.readText()).jsonObject["data_version"]?.jsonPrimitive?.content
            }
        } catch (_: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            // A damaged meta file must not stop the app: it is read as "no data version".
            Log.e(TAG, "unreadable $ASSET_META", e)
            null
        }
    }
}
