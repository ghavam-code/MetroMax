package ir.metromax.online

import android.content.Context
import ir.metromax.BuildConfig
import ir.metromax.data.reference.OfflineSet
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

/** Serializes background refresh and first activation so a waiting screen can reuse an installed bundle. */
class ReferenceUpdates(private val context: Context, private val account: AppAccount) {
    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Returns null when ready or already current. Background refresh never replaces a good file on failure. */
    suspend fun check(initial: Boolean = false, progress: (Float) -> Unit = {}): ReferenceIssue? = lock.withLock {
        val installed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ReferenceDatabase.available(context) && !ReferenceDatabase.needsRepair(context)
        }
        if (initial && installed) return@withLock null
        val have = if (installed) ReferenceDatabase.installedVersion(context) ?: 0 else 0
        fetch(installed, have, retrySession = initial, progress = progress)
    }

    /** Retry only an explicitly rejected session once, keeping the install lock across registration. */
    private suspend fun fetch(installed: Boolean, have: Long, retrySession: Boolean, progress: (Float) -> Unit): ReferenceIssue? {
        val registration = account.tokenResult()
        if (registration !is ServerResult.Ok) return registration.referenceIssue()
        val args = buildJsonObject {
            put("p_token", registration.value)
            put("p_have", have)
            put("p_app_version", BuildConfig.VERSION_CODE)
        }
        val response = ServerApi.call("verified_reference", args)
        if (response !is ServerResult.Ok) {
            if (response == ServerResult.SessionEnded) {
                account.forgetRejected(registration.value)
                if (retrySession) return fetch(installed, have, retrySession = false, progress = progress)
            }
            return response.referenceIssue()
        }
        if (response.value == kotlinx.serialization.json.JsonNull) {
            return if (installed) null else ReferenceIssue.UNAVAILABLE
        }
        val answer = response.value as? JsonObject ?: return ReferenceIssue.INVALID
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            progress(VERIFYING)
            val bundle = try {
                verifiedBundle(answer, have, BuildConfig.VERSION_CODE)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                ir.metromax.monitoring.Monitor.report(ir.metromax.monitoring.ErrorCategory.PACKAGE_VALIDATION, e)
                android.util.Log.w("ReferenceUpdates", "Rejected route package: " + e.javaClass.simpleName)
                return@withContext ReferenceIssue.INVALID
            }
            if (!BuildConfig.DEBUG) {
                val previous = ReferenceDatabase.installedVersion(context) ?: 0L
                if (bundle.first < previous) return@withContext ReferenceIssue.INVALID
                OfflineDelivery.fetch(context, registration.value, bundle.first, progress)?.let { return@withContext it }
            }
            progress(1f)
            ReferenceImport.install(context, bundle.first, bundle.second)
            if (!BuildConfig.DEBUG) OfflineSet.retain(context, bundle.first)
            null
        }
    }

    companion object {
        /** Validate the signed metadata and exact payload before any write to the local database. */
        internal fun verifiedBundle(answer: JsonObject, have: Long, appVersion: Int): Pair<Long, ByteArray> {
            require(answer.getValue("dataset").jsonPrimitive.content == DATASET)
            val version = requireNotNull(answer.getValue("version").jsonPrimitive.longOrNull)
            val minApp = requireNotNull(answer.getValue("min_app_version").jsonPrimitive.intOrNull)
            require(version > have && minApp in 0..appVersion)
            val checksum = answer.getValue("checksum_sha256").jsonPrimitive.content
            require(Signatures.verify(message(DATASET, version, checksum, minApp),
                answer.getValue("signature").jsonPrimitive.content))
            val bytes = Signatures.hex(answer.getValue("data").jsonPrimitive.content)
            require(sha256(bytes) == checksum)
            return version to bytes
        }

        const val VERIFYING = 0.01f
        const val DATASET = "network_rows_v1"
        fun message(dataset: String, version: Long, checksum: String, minApp: Int) =
            "metromax-bundle-v1|$dataset|$version|$checksum|$minApp"

        fun sha256(data: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    }
}
