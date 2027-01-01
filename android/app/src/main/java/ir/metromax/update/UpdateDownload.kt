package ir.metromax.update

import android.content.Context
import androidx.work.*
import ir.metromax.MetroApp
import kotlinx.serialization.json.Json

/** Only explicit downloads survive UI disposal. Installation always requires a foreground action. */
internal class UpdateDownload(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val info = inputData.getString(MANIFEST)?.let(UpdateInfo::parse) ?: return Result.failure()
        val app = applicationContext as MetroApp
        if (!UpdatePolicy.enabled || !UpdatePolicy.newer(info) ||
            app.container.baseSettings.settings.value.publishedVersion != info.versionName
        ) return Result.failure()
        var last = -1
        val file = AppUpdater(app).download(info) { fraction ->
            val percent = (fraction * 100).toInt()
            if (percent > last) {
                last = percent
                setProgress(workDataOf(PERCENT to percent))
            }
        }
        return if (file != null) Result.success() else Result.failure()
    }

    companion object {
        private const val MANIFEST = "manifest"
        const val PERCENT = "percent"
        fun name(info: UpdateInfo) = "update-${info.sha256}"

        /** WorkManager keeps one transfer for this immutable APK even across process restarts. */
        fun start(manager: WorkManager, info: UpdateInfo) {
            if (!UpdatePolicy.enabled || !UpdatePolicy.newer(info)) return
            val request = OneTimeWorkRequestBuilder<UpdateDownload>()
                .setInputData(workDataOf(MANIFEST to Json.encodeToString(UpdateInfo.serializer(), info.copy(notes = ""))))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            manager.enqueueUniqueWork(name(info), ExistingWorkPolicy.KEEP, request)
        }
    }
}
