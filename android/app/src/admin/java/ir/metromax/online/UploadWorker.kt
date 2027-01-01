package ir.metromax.online

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.metromax.BuildConfig
import ir.metromax.MetroApp
import ir.metromax.data.journal.RecordingFiles
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive

/**
 * The data the admin edition collects on the phone (finished rides and surveys) goes to the online
 * database (table phone_uploads). Sent files remain available for sharing. Runs through WorkManager whenever there is
 * a network: every few hours, and right after an outing ends ([uploadSoon]). Nothing of a running outing is written yet.
 * The user edition collects nothing, so this never runs there.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = uploadLock.withLock {
        try {
            upload()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Recording preparation failed: ${error.javaClass.simpleName}")
            Result.retry()
        }
    }

    private val limits by lazy { applicationContext.getSharedPreferences("upload_limits", Context.MODE_PRIVATE) }

    /** Both scheduled and immediate work must respect the same throttle across restarts. */
    private fun retry(header: String?): Result {
        RetryAfter.until(header, System.currentTimeMillis())?.let {
            if (!limits.edit().putLong(RETRY_AT, it).commit()) Log.w(TAG, "Upload throttle not persisted")
        }
        return Result.retry()
    }

    private suspend fun upload(): Result {
        if (!BuildConfig.ADMIN_EDITION) return Result.success()
        if (limits.getLong(RETRY_AT, 0) > System.currentTimeMillis()) return Result.retry()
        val container = (applicationContext as MetroApp).container
        val recordings = RecordingFiles(applicationContext)
        val dir = recordings.dir
        val deviceId = container.settings.deviceId()
        val referenceVersion = try {
            container.reference.get().dataVersion
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read the reference version", error)
            null
        }
        // Files left by an earlier run that could not send them go first.
        while (container.journal.export(
            dir = dir,
            deviceId = deviceId,
            appVersion = BuildConfig.VERSION_NAME,
            referenceDataVersion = referenceVersion,
            activeSessionId = container.tracking.state.value.sessionId,
            outingOpen = container.tracking.state.value.running,
        ) != null) kotlinx.coroutines.yield()
        if (!OnlineDatabase.configured) return Result.success()
        val files = dir.listFiles { f -> f.extension == "json" }?.sortedBy { it.name } ?: return Result.retry()
        // A file the server refuses (too large) must not keep the later ones on the phone: it is passed over and tried
        // again next time. Only a failure of the connection itself stops the run.
        var approvedToken: String? = null
        for (file in files) {
            if (recordings.isSent(file.name)) {
                container.journal.delivered(file.name)
                continue
            }
            val sent = try {
                // Never register a guest just to send a recording. The server checks ownership again.
                if (!container.profile.profile.first().verified) return Result.success()
                val token = container.serverAccount.existingToken() ?: return Result.retry()
                if (approvedToken != token) {
                    when (val gate = ServerApi.call("recording_allowed", ServerApi.args(token))) {
                        is ServerResult.Ok -> if (gate.value != JsonPrimitive(true)) return Result.success()
                        ServerResult.SessionEnded -> return Result.success()
                        ServerResult.Offline -> return Result.retry()
                        is ServerResult.Failed -> return if (UploadDecision.transient(gate.code))
                            retry(gate.retryAfter) else Result.success()
                    }
                    approvedToken = token
                }
                if (container.serverAccount.existingToken() != token) return Result.retry()
                OnlineDatabase.uploadRecording { out ->
                    val w = out.writer(Charsets.UTF_8)
                    w.write("""{"p_token":${JsonPrimitive(token)},"p_version":${JsonPrimitive(BuildConfig.VERSION_NAME)},"p_file":${JsonPrimitive(file.name)},"p_contents":""")
                    w.flush()
                    ir.metromax.data.journal.RecordingVault.copy(file, out)
                    w.write("}")
                    w.flush()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Recording upload failed: ${error.javaClass.simpleName}")
                if (error is java.security.GeneralSecurityException || error is IllegalArgumentException ||
                    error is java.io.EOFException || error is java.io.FileNotFoundException) continue
                return Result.retry()
            }
            when (UploadDecision.classify(sent.code, sent.body)) {
                UploadDecision.STOP -> return Result.success()
                UploadDecision.RETRY -> return retry(sent.retryAfter)
                UploadDecision.SKIP -> {
                    Log.w(TAG, "Recording rejected, kept locally (HTTP ${sent.code})")
                    continue
                }
                UploadDecision.ACCEPT -> Unit
            }
            recordings.markSent(file.name)
            container.journal.delivered(file.name)
        }
        // The rows of sent sessions leave the phone's journal; their files stay.
        container.history.ready()
        container.journal.deleteExported()
        return Result.success()
    }

    companion object {
        private val uploadLock = Mutex()
        private const val RETRY_AT = "retry_at"
        private const val TAG = "UploadWorker"
        private const val PERIODIC = "upload-collected-data"

        /** The unique work started right after a recording ends; the screens watch it to show the new file. */
        const val NOW_WORK_NAME = "upload-collected-data-now"

        private val online =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()


        /** Called once at start: keeps the periodic upload scheduled (the admin edition only). */
        fun schedule(context: Context) {
            if (!BuildConfig.ADMIN_EDITION) return
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UploadWorker>(3, TimeUnit.HOURS).setConstraints(online)
                    .build(),
            )
        }

        /** An outing just ended: export its pieces as one file even offline; retry failed uploads. */
        fun uploadSoon(context: Context) {
            if (!BuildConfig.ADMIN_EDITION) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW_WORK_NAME, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<UploadWorker>().build(),
            )
        }
    }
}
