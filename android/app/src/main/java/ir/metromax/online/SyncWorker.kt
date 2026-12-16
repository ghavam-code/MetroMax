package ir.metromax.online

import kotlinx.coroutines.flow.first

import android.content.Context
import android.util.Log
import ir.metromax.BuildConfig
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.metromax.AppContainer
import ir.metromax.MetroApp
import ir.metromax.data.outbox.OutboxEntity
import ir.metromax.data.outbox.OutboxType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.TimeUnit

/**
 * The phone's side of the online database, in both editions, whenever there is a network (at start, when the app comes
 * to the front, after a ride and every 6 hours): the server's settings, then the outbox (rides first), then what the
 * server holds for this person (points, verification, signed subscription) and newer metro data. A row leaves the outbox only when the server answered for it; a connection
 * failure keeps everything for the next run.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!OnlineDatabase.configured) return Result.success()
        val container = (applicationContext as MetroApp).container
        if (container.profile.profile.first().verified) {
            container.login.submit(LoginRequest(LoginAction.CHECK))
        }
        container.rideOutbox.backfill()
        val token = container.serverAccount.token() ?: return Result.retry()
        // Debug builds must not push test rides or quiz points into the live outbox (owner, Dec 2026).
        if (!BuildConfig.DEBUG) {
            // Rides first (the points of missions and quizzes may depend on nothing else, but rides matter most).
            for ((type, function, param) in KINDS) {
                when (drain(container, token, type, function, param)) {
                    ServerResult.SessionEnded -> {
                        container.serverAccount.forgetRejected(token); return Result.retry()
                    }

                    ServerResult.Offline -> return Result.retry()
                    else -> Unit
                }
            }
        }
        refreshMe(container, token)
        refreshEntitlement(container, token)
        try {
            container.referenceUpdates.check()?.let { issue ->
                Log.w(TAG, "Reference refresh unavailable: $issue")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "reference check failed", error)
        }
        if (container.baseSettings.settings.value.sendRecentBugs) {
            when (container.recentCrashes.send(token)) {
                ServerResult.SessionEnded -> {
                    container.serverAccount.forgetRejected(token); return Result.retry()
                }

                is ServerResult.Ok -> Unit
                else -> return Result.retry()
            }
        }
        return Result.success()
    }

    /**
     * Sends every item of one kind in batches; Ok when the outbox has nothing more of it to send now. A batch the server
     * refused as a whole goes one by one, so a single bad item cannot hold the others back.
     */
    private suspend fun drain(
        container: AppContainer,
        token: String,
        type: String,
        function: String,
        param: String
    ): ServerResult<Unit> {
        val outbox = container.outbox
        while (true) {
            val batch = outbox.next(type, BATCH, MAX_ATTEMPTS)
            if (batch.isEmpty()) return ServerResult.Ok(Unit)
            when (val r = send(token, function, param, batch)) {
                is ServerResult.Ok -> if (r.value.isEmpty()) return ServerResult.Ok(Unit) else outbox.remove(
                    r.value
                )

                ServerResult.SessionEnded -> return ServerResult.SessionEnded
                ServerResult.Offline -> return ServerResult.Offline
                is ServerResult.Failed -> {
                    if (batch.size == 1) {
                        outbox.failed(
                            batch.map { it.id },
                            "${r.code} ${r.message}".take(200)
                        ); continue
                    }
                    for (item in batch) when (val one =
                        send(token, function, param, listOf(item))) {
                        is ServerResult.Ok -> outbox.remove(one.value.ifEmpty { listOf(item.id) })
                        is ServerResult.Failed -> outbox.failed(
                            listOf(item.id),
                            "${one.code} ${one.message}".take(200)
                        )

                        ServerResult.SessionEnded -> return ServerResult.SessionEnded
                        ServerResult.Offline -> return ServerResult.Offline
                    }
                }
            }
        }
    }

    /** Sends one batch; the ids the server answered for (taken or refused), which may leave the outbox. */
    private suspend fun send(
        token: String,
        function: String,
        param: String,
        batch: List<OutboxEntity>
    ): ServerResult<List<String>> {
        val items = JsonArray(batch.map { Json.parseToJsonElement(it.payload) })
        return when (val r = ServerApi.call(function, ServerApi.args(token, param to items))) {
            is ServerResult.Ok -> {
                val answer = r.value.jsonObject
                answer["refused"]?.jsonArray?.takeIf { it.isNotEmpty() }
                    ?.let { Log.w(TAG, "$function refused: $it") }
                ServerResult.Ok(
                    listOf(
                        "accepted",
                        "refused"
                    ).flatMap { key ->
                        answer[key]?.jsonArray.orEmpty()
                            .mapNotNull { it.jsonPrimitive.contentOrNull }
                    })
            }

            ServerResult.SessionEnded -> ServerResult.SessionEnded
            ServerResult.Offline -> ServerResult.Offline
            is ServerResult.Failed -> r
        }
    }

    /**
     * The server's own count (points, medals, rank): what the app shows as confirmed; and its verification level, which
     * only the server raises (the provider's check), taken into the profile.
     */
    private suspend fun refreshMe(container: AppContainer, token: String) {
        val reply = ServerApi.call("app_me", ServerApi.args(token))
        if (reply == ServerResult.SessionEnded) container.serverAccount.forgetRejected(token)
        val text = (reply as? ServerResult.Ok)?.value?.toString() ?: return
        val kyc = Standing.parse(text)?.kycLevel ?: return
        container.serverAccount.current(token) {
            container.serverStanding.save(text)
            container.profile.update { it.withServerKyc(kyc) }
        }
    }

    /** The signed subscription end: believed only when its signature checks out for this user. */
    private suspend fun refreshEntitlement(container: AppContainer, token: String) {
        val answer =
            (ServerApi.call("app_entitlement", ServerApi.args(token)) as? ServerResult.Ok)?.value
                ?: return
        val until = Entitlement.parse(answer.toString())
            ?.verifiedUntil(container.serverAccount.userId, System.currentTimeMillis()) ?: return
        // The server's signed end is the final word (the phone's own 14 first days only bridge until this first answer).
        // Pro does not require verification (owner, Dec 2026).
        container.serverAccount.current(token) {
            container.profile.update { it.copy(proUntil = until) }
        }
    }

    companion object {
        private const val TAG = "SyncWorker"

        /** After this many failures an item stays on the phone but is no longer sent. */
        private const val MAX_ATTEMPTS = 10
        private const val BATCH = 50

        /** What the outbox sends, in this order: (outbox type, server function, its parameter). */
        private val KINDS = listOf(
            Triple(OutboxType.RIDE, "submit_rides", "p_rides"),
            Triple(OutboxType.POINTS, "submit_points", "p_events"),
        )
        private const val PERIODIC = "sync-server"
        private const val NOW = "sync-server-now"
        private val online =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Called once at start: keeps the periodic sync scheduled and runs one now. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(online)
                    .build()
            )
            soon(context)
        }

        /** Something new waits (a ride ended): sent as soon as there is a network. */
        fun soon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
            )
        }

        /** The app came to the front: a sync unless one is waiting or running (never cut short). */
        fun onForeground(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
            )
        }
    }
}
