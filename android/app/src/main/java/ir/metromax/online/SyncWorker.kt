package ir.metromax.online

import kotlinx.coroutines.flow.first

import android.content.Context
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
import ir.metromax.AppContainer
import ir.metromax.MetroApp
import ir.metromax.data.outbox.OutboxType
import ir.metromax.missions.MissionEngine
import ir.metromax.missions.Missions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * The phone's side of the online database, in both editions, whenever there is a network (at start, when the app comes
 * to the front, after a ride and every 6 hours): the server's settings, then the outbox (rides first), then what the
 * server holds for this person (points, verification, signed subscription) and newer metro data. A row leaves the outbox only when the server answered for it; a connection
 * failure keeps everything for the next run.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = syncLock.withLock {
        try {
            synchronize()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Sync interrupted: ${error.javaClass.simpleName}")
            Result.retry()
        }
    }

    private suspend fun synchronize(): Result {
        if (!OnlineDatabase.configured) return Result.success()
        val container = (applicationContext as MetroApp).container
        if (container.profile.profile.first().verified) {
            container.login.submit(LoginRequest(LoginAction.CHECK))
        }
        container.rideOutbox.backfill()
        val token = container.serverAccount.token() ?: return Result.retry()
        val account = container.serverAccount
        var owner: Long? = null
        if (!account.current(token) { owner = account.userId }) return Result.retry()
        val passenger = owner ?: return Result.retry()
        account.firstGuest?.let { container.outbox.bindFirstGuest(it) }
        var pending = false
        for ((type, function, param) in KINDS) {
            val drain = OutboxDrain(container.outbox) { items ->
                if (!account.current(token) {}) ServerResult.SessionEnded
                else ServerApi.call(function, ServerApi.args(token, param to items))
            }
            when (drain.run(passenger, type)) {
                ServerResult.SessionEnded -> {
                    account.forgetRejected(token)
                    return Result.retry()
                }
                is ServerResult.Ok -> Unit
                else -> pending = true
            }
        }
        refreshMe(container, token)
        pushAccount(container, token)
        refreshAnnouncements(container, token)
        refreshNotifications(container, token)
        refreshEntitlement(container, token)
        try {
            container.referenceUpdates.check()?.let {
                Log.w(TAG, "Reference refresh unavailable")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "reference check failed: ${error.javaClass.simpleName}")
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
        return if (pending) Result.retry() else Result.success()
    }

    /**
     * The server's own count (points, medals, rank): what the app shows as confirmed; and its verification level, which
     * only the server raises (the provider's check), taken into the profile.
     */
    private suspend fun refreshMe(container: AppContainer, token: String) {
        val reply = ServerApi.call("app_me", ServerApi.args(token))
        if (reply == ServerResult.SessionEnded) container.serverAccount.forgetRejected(token)
        val me = (reply as? ServerResult.Ok)?.value as? JsonObject ?: return
        val id = (me["user_id"] as? JsonPrimitive)?.longOrNull ?: return
        val text = me.toString()
        val kyc = Standing.parse(text)?.kycLevel ?: return
        val response = ServerApi.call("app_restore", ServerApi.args(token))
        if (response == ServerResult.SessionEnded) container.serverAccount.forgetRejected(token)
        val restoredText = (response as? ServerResult.Ok)?.value?.toString() ?: return
        val restored = AccountRestore.parse(restoredText) ?: return
        container.serverAccount.current(token) {
            if (id != container.serverAccount.userId || restored.kycLevel != kyc) return@current
            container.serverStanding.save(text)
            container.serverStanding.saveRestore(restored)
            container.profile.restore(kyc, restored.mobile, restored.nationalCode) { p ->
                val named = p.firstName.isBlank() && restored.firstName.isNotBlank()
                p.copy(
                    firstName = if (named) restored.firstName else p.firstName,
                    lastName = if (named) restored.lastName else p.lastName,
                    avatar = if (named && restored.avatar != null) restored.avatar else p.avatar,
                    quizPoints = maxOf(p.quizPoints, restored.quizPoints),
                    quizCorrect = maxOf(p.quizCorrect, restored.quizCorrect),
                    missionPoints = maxOf(p.missionPoints, restored.missionPoints),
                )
            }
            container.missions.restore(restored.missions)
        }
    }

    /** The phone's name, avatar and mission progress, so the next install can download them. */
    private suspend fun pushAccount(container: AppContainer, token: String) {
        val profile = container.profile.profile.first()
        if (!container.serverAccount.current(token) {}) return
        if (profile.firstName.isNotBlank()) {
            ServerApi.call(
                "save_profile",
                ServerApi.args(
                    token,
                    "p_first_name" to JsonPrimitive(profile.firstName),
                    "p_last_name" to JsonPrimitive(profile.lastName),
                    "p_avatar_id" to JsonPrimitive(profile.avatar),
                ),
            )
        }
        val now = System.currentTimeMillis()
        val rows = container.missions.state.first().progress.mapNotNull { (id, progress) ->
            val def = Missions.byId(id) ?: return@mapNotNull null
            if (progress.periodKey != MissionEngine.periodKey(def.period, now)) return@mapNotNull null
            buildJsonObject {
                put("mission_id", id)
                put("period_key", progress.periodKey)
                put("progress", progress.count)
                put("claimed", progress.claimed)
            }
        }
        if (rows.isNotEmpty() && container.serverAccount.current(token) {}) {
            ServerApi.call("save_mission_progress", ServerApi.args(token, "p_rows" to JsonArray(rows)))
        }
    }

    /** The owner's published messages: into the in-app inbox (and one phone notice for a new one). */
    private suspend fun refreshAnnouncements(container: AppContainer, token: String) {
        val reply = ServerApi.call("app_announcements", ServerApi.args(token))
        if (reply == ServerResult.SessionEnded) {
            container.serverAccount.forgetRejected(token)
            return
        }
        val text = (reply as? ServerResult.Ok)?.value?.toString() ?: return
        val rows = ServerAnnouncement.parseList(text)
        if (rows.isEmpty()) return
        container.serverAccount.current(token) {
            AnnouncementInbox.apply(applicationContext, container.inbox, rows)
        }
    }

    /** Personal rows from the notification table: into the inbox, then marked read on the server. */
    private suspend fun refreshNotifications(container: AppContainer, token: String) {
        val reply = ServerApi.call("app_notifications", ServerApi.args(token))
        if (reply == ServerResult.SessionEnded) {
            container.serverAccount.forgetRejected(token)
            return
        }
        val text = (reply as? ServerResult.Ok)?.value?.toString() ?: return
        val rows = ServerNotification.parseList(text)
        if (rows.isEmpty()) return
        container.serverAccount.current(token) {
            NotificationInbox.apply(applicationContext, container.inbox, rows)
            val ids = JsonArray(rows.map { JsonPrimitive(it.id) })
            ServerApi.call(
                "notification_mark_read",
                ServerApi.args(token, "p_ids" to ids),
            )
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

        private val syncLock = Mutex()

        /** What the outbox sends, in this order: (outbox type, server function, its parameter). */
        private val KINDS = listOf(
            Triple(OutboxType.RIDE, "submit_rides_v2", "p_rides"),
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
                NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
            )
        }

        /** The app came to the front: a sync unless one is waiting or running (never cut short). */
        fun onForeground(context: Context) {
            val container = (context.applicationContext as MetroApp).container
            container.appScope.launch(Dispatchers.IO) {
                try {
                    container.referenceUpdates.checkRestrictedNetwork()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Foreground reference check failed: ${error.javaClass.simpleName}")
                }
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
            )
        }
    }
}
