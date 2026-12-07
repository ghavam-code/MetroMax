package ir.metromax.online

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import ir.metromax.BuildConfig
import ir.metromax.security.Signatures
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest

/**
 * Newer metro data from the server (docs/DATABASE_DESIGN.md §10): a bundle the owner signed
 * (tools/publish/publish_reference.py). It is checked (signature, checksum, the app's minimum version, that it is a
 * sound database of the same layout) and only then put aside; ReferenceDatabase takes it at the next start. Anything
 * wrong leaves the current data as it is.
 */
class ReferenceUpdates(private val context: Context, private val installedVersion: () -> Long?) {

    /** Asks for a newer bundle and stages it; true when one is waiting for the next start. */
    suspend fun check(): Boolean {
        val have = installedVersion() ?: return false
        val args = buildJsonObject { put("p_dataset", DATASET); put("p_have", have); put("p_app_version", BuildConfig.VERSION_CODE) }
        val answer = (ServerApi.call("reference_bundle_newer", args) as? ServerResult.Ok)?.value ?: return false
        if (answer is JsonNull || answer !is JsonObject) return false
        return runCatching { stage(answer) }.getOrElse { e -> Log.e(TAG, "a reference bundle was refused", e); false }
    }

    private fun stage(o: JsonObject): Boolean {
        val version = o["version"]!!.jsonPrimitive.longOrNull!!
        val checksum = o["checksum_sha256"]!!.jsonPrimitive.contentOrNull!!
        val minApp = o["min_app_version"]?.jsonPrimitive?.intOrNull ?: 0
        val signature = o["signature"]!!.jsonPrimitive.contentOrNull!!
        check(Signatures.verify(message(DATASET, version, checksum, minApp), signature)) { "bad signature" }
        check(minApp <= BuildConfig.VERSION_CODE) { "needs a newer app" }
        val data = Signatures.hex(o["data"]!!.jsonPrimitive.contentOrNull!!)
        check(sha256(data) == checksum) { "checksum differs" }
        val dir = File(context.filesDir, FOLDER).apply { mkdirs() }
        val part = File(dir, "metro-$version.db.part")
        part.writeBytes(data)
        check(sound(part)) { "not a sound reference database" }
        val staged = File(dir, STAGED)
        staged.delete()
        check(part.renameTo(staged)) { "could not put the bundle aside" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_STAGED, version).apply()
        Log.i(TAG, "reference data $version waits for the next start")
        return true
    }

    /** Opens, checks integrity and that it has the same Room layout as the data the app runs on now. */
    private fun sound(file: File): Boolean {
        val current = context.getDatabasePath(DB_NAME)
        fun identity(db: SQLiteDatabase): String? = db.rawQuery("SELECT identity_hash FROM room_master_table LIMIT 1", null)
            .use { if (it.moveToFirst()) it.getString(0) else null }
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val ok = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
            val layout = !current.exists() || SQLiteDatabase.openDatabase(current.path, null, SQLiteDatabase.OPEN_READONLY).use { now ->
                identity(now) == identity(db) && now.version == db.version
            }
            ok && layout
        }
    }

    companion object {
        private const val TAG = "ReferenceUpdates"
        const val DATASET = "network"
        const val DB_NAME = "metro_reference.db"
        const val FOLDER = "reference_update"
        const val STAGED = "metro-staged.db"
        const val PREFS = "reference_update"
        const val KEY_STAGED = "staged_version"

        /** What the owner's tool signs (tools/publish/publish_reference.py `message`). */
        fun message(dataset: String, version: Long, checksum: String, minApp: Int) = "metromax-bundle-v1|$dataset|$version|$checksum|$minApp"

        fun sha256(data: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

        /** The staged bundle and its version, when one is waiting. */
        fun staged(context: Context): Pair<File, Long>? {
            val file = File(File(context.filesDir, FOLDER), STAGED)
            val version = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_STAGED, 0)
            return if (file.exists() && version > 0) file to version else null
        }

        fun clearStaged(context: Context) {
            File(File(context.filesDir, FOLDER), STAGED).delete()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_STAGED).apply()
        }
    }
}
