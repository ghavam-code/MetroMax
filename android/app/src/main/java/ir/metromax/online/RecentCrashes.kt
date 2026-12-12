package ir.metromax.online

import android.content.Context
import android.os.Build
import android.util.Log
import ir.metromax.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.util.UUID

/** Keeps bounded diagnostic records in private no-backup storage; retries reuse the same event id. */
class RecentCrashes(context: Context) {
    private val directory by lazy { File(context.noBackupFilesDir, "recent_crashes") }

    /** Captures only frame identities on fatal termination and always delegates to Android's crash handler. */
    fun install() {
        val prior = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = Thread({
                    try {
                        record(error)
                    } catch (failure: Throwable) {
                        Log.w(TAG, "Could not save crash type", failure)
                    }
                }, "metro-crash-writer")
                writer.start()
                writer.join(WRITE_TIMEOUT_MS)
            } finally {
                prior.uncaughtException(thread, error)
            }
        }
    }

    /** Publishes a complete file atomically so a worker cannot read a partially written crash. */
    @Synchronized
    private fun record(error: Throwable) {
        check(directory.isDirectory || directory.mkdirs())
        val at = Instant.now()
        val key = UUID.randomUUID().toString()
        val trace = (listOf(error.javaClass.name) + error.stackTrace.take(FRAMES).map {
            "${it.className}.${it.methodName}:${it.lineNumber}"
        }).joinToString("\n").take(MAX_TRACE)
        val pending = File(directory, "$key.tmp")
        pending.writeText(buildJsonObject {
            put("p_event", key); put("p_trace", trace); put("p_version", BuildConfig.VERSION_CODE)
            put("p_android", Build.VERSION.SDK_INT); put("p_at", at.toString())
        }.toString())
        check(pending.renameTo(File(directory, "${at.toEpochMilli()}-$key.json")))
        files().dropLast(LIMIT).forEach { old ->
            if (!old.delete()) Log.w(TAG, "Could not prune diagnostic record")
        }
    }

    /** Acknowledged records alone are removed; the RPC deduplicates overlapping WorkManager runs. */
    suspend fun send(token: String): ServerResult<*> {
        for (file in files().takeLast(LIMIT)) {
            val text = try {
                file.readText()
            } catch (error: java.io.FileNotFoundException) {
                if (file.exists()) throw error else continue
            }
            val args =
                Json.parseToJsonElement(text).jsonObject + ("p_token" to JsonPrimitive(token))
            val response = ServerApi.call("submit_recent_crash", JsonObject(args))
            if (response !is ServerResult.Ok) return response
            if (response.value.jsonPrimitive.booleanOrNull != true) return response
            if (!file.delete() && file.exists()) Log.w(
                TAG,
                "Could not remove acknowledged diagnostic"
            )
        }
        return ServerResult.Ok(Unit)
    }

    private fun files() =
        directory.listFiles { f -> f.extension == "json" }?.sortedBy { it.name }.orEmpty()

    private companion object {
        const val WRITE_TIMEOUT_MS = 1_000L
        const val LIMIT = 100
        const val FRAMES = 24
        const val MAX_TRACE = 4096
        const val TAG = "RecentCrashes"
    }
}
