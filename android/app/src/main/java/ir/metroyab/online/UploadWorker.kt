package ir.metroyab.online

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.metroyab.BuildConfig
import ir.metroyab.MetroApp
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The data the development version collects on the phone (finished rides and surveys) goes to the online
 * database (table phone_uploads) and is then removed from the phone. Runs through WorkManager whenever there is
 * a network: every few hours, and right after a ride ends ([uploadSoon]). The ride being recorded is never sent.
 * The published version collects nothing, so this never runs there.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!BuildConfig.DATA_COLLECTION || !OnlineDatabase.configured) return Result.success()
        val container = (applicationContext as MetroApp).container
        val dir = File(applicationContext.cacheDir, "uploads")
        val deviceId = container.settings.deviceId()
        // Files left by an earlier run that could not send them go first.
        container.journal.export(
            dir = dir, deviceId = deviceId, appVersion = BuildConfig.VERSION_NAME, referenceDataVersion = null,
            activeSessionId = container.tracking.state.value.sessionId,
        )
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
        for (file in files) {
            val sent = runCatching {
                OnlineDatabase.insert(TABLE) { out ->
                    val w = out.writer(Charsets.UTF_8)
                    w.write("{\"phone_id\":${quote(deviceId)},\"app_version\":${quote(BuildConfig.VERSION_NAME)},\"file_name\":${quote(file.name)},\"contents\":")
                    w.flush()
                    file.inputStream().use { it.copyTo(out) }
                    w.write("}")
                    w.flush()
                }
            }.getOrDefault(false)
            if (!sent) return Result.retry()
            file.delete()
        }
        // Sent: the phone keeps nothing of them.
        container.journal.deleteExported()
        return Result.success()
    }

    companion object {
        private const val TABLE = "phone_uploads"
        private const val PERIODIC = "upload-collected-data"
        private const val NOW = "upload-collected-data-now"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

        /** Called once at start: keeps the periodic upload scheduled (the development version only). */
        fun schedule(context: Context) {
            if (!BuildConfig.DATA_COLLECTION) return
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UploadWorker>(3, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }

        /** A ride or survey just ended: send it as soon as there is a network. */
        fun uploadSoon(context: Context) {
            if (!BuildConfig.DATA_COLLECTION) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<UploadWorker>().setConstraints(online).build(),
            )
        }
    }
}
