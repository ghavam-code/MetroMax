package ir.metromax.online

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import androidx.work.*
import ir.metromax.MetroApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Refreshes settings independently of uploads and account registration, including after process death. */
class SettingsSync(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!OnlineDatabase.configured) return Result.success()
        return if ((applicationContext as MetroApp).container.baseSettings.refresh()) Result.success() else Result.retry()
    }

    companion object {
        private const val PERIODIC = "settings-hourly"
        private const val CONNECTED = "settings-connected"
        private val online =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** One callback for the application lifetime; capability changes only trigger work on gaining usable internet. */
        fun schedule(app: MetroApp) {
            val manager = WorkManager.getInstance(app)
            manager.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SettingsSync>(
                    SettingsFreshness.BACKGROUND_MS,
                    TimeUnit.MILLISECONDS
                )
                    .setConstraints(online).build()
            )
            fun soon() {
                manager.enqueueUniqueWork(
                    CONNECTED, ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<SettingsSync>().setConstraints(online).build()
                )
            }
            soon()
            val connectivity =
                ContextCompat.getSystemService(app, ConnectivityManager::class.java) ?: return
            app.container.appScope.launch {
                while (true) {
                    delay(SettingsFreshness.FOREGROUND_MS)
                    val capabilities =
                        connectivity.getNetworkCapabilities(connectivity.activeNetwork)
                    if (OnlineDatabase.configured && capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) {
                        app.container.baseSettings.refresh()
                    }
                }
            }
            connectivity.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    private var valid: Network? = null
                    override fun onCapabilitiesChanged(
                        network: Network,
                        caps: NetworkCapabilities
                    ) {
                        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                            if (valid != network && OnlineDatabase.configured) app.container.appScope.launch {
                                // A queued retry may already be in backoff: a newly validated network gets a fresh attempt.
                                if (!app.container.baseSettings.refresh()) soon()
                            }
                            valid = network
                        } else if (valid == network) valid = null
                    }

                    override fun onLost(network: Network) {
                        if (valid == network) valid = null
                    }
                })
        }
    }
}
