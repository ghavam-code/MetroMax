package ir.metromax.online

import android.content.Context
import ir.metromax.BuildConfig
import ir.metromax.data.reference.ReferenceDatabase
import ir.metromax.data.reference.ReferenceImport
import ir.metromax.security.Signatures
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest

/**
 * Newer metro data from the server (docs/DATABASE_DESIGN.md §10): a bundle the owner signed
 * (tools/publish/publish_reference.py). It is checked (signature, checksum, the app's minimum version, that it is a
 * sound database of the same layout) and only then put aside; ReferenceDatabase takes it at the next start. Anything
 * wrong leaves the current data as it is.
 */
class ReferenceUpdates(private val context: Context, private val token: suspend () -> String?) {
    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Serializes initial activation and refresh; imports verified rows straight into SQLCipher. */
    suspend fun check(): Boolean = lock.withLock {
        val have =
            if (ReferenceDatabase.available(context)) ReferenceDatabase.installedVersion(context)
                ?: 0 else 0
        val args = buildJsonObject {
            put("p_token", token() ?: return false)
            put("p_have", have)
            put("p_app_version", BuildConfig.VERSION_CODE)
        }
        val answer =
            (ServerApi.call("verified_reference", args) as? ServerResult.Ok)?.value as? JsonObject
                ?: return false
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val version =
                answer.getValue("version").jsonPrimitive.longOrNull ?: return@withContext false
            val checksum = answer.getValue("checksum_sha256").jsonPrimitive.content
            val minApp = answer.getValue("min_app_version").jsonPrimitive.intOrNull
                ?: return@withContext false
            check(version > have && minApp <= BuildConfig.VERSION_CODE)
            check(
                Signatures.verify(
                    message(DATASET, version, checksum, minApp),
                    answer.getValue("signature").jsonPrimitive.content
                )
            )
            val bytes = Signatures.hex(answer.getValue("data").jsonPrimitive.content)
            check(sha256(bytes) == checksum)
            ReferenceImport.install(context, version, bytes)
            true
        }
    }

    companion object {
        const val DATASET = "network_rows_v1"
        fun message(dataset: String, version: Long, checksum: String, minApp: Int) =
            "metromax-bundle-v1|$dataset|$version|$checksum|$minApp"

        fun sha256(data: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    }
}
