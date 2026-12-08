package ir.metromax

import ir.metromax.online.SyncWorker
import android.app.Application
import kotlinx.coroutines.launch
import ir.metromax.notify.AppTargets
import ir.metromax.online.UploadWorker
import ir.metromax.notify.Notifications
import ir.metromax.tracking.TrackingService
import ir.metromax.ui.AlarmActivity
import ir.metromax.ui.MainActivity
import ir.metromax.notify.AppVolume

class MetroApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Where notifications lead: set here, so the notification code needs neither the ui nor the service.
        AppTargets.main = MainActivity::class.java
        AppTargets.alarm = AlarmActivity::class.java
        AppTargets.service = TrackingService::class.java
        BuildExpiry.now(this)   // loads the latest time ever seen
        container = AppContainer(this)
        container.recentCrashes.install()
        // Rides recorded before the history existed are taken over before any upload can delete them.
        container.appScope.launch { container.history.ready() }
        // A run that died while the alarm stream was at full leaves the phone's own level to be put back.
        AppVolume.restoreLeftover(this)
        Notifications.createChannels(this)
        // The admin edition sends what it collected whenever there is a network (WorkManager).
        UploadWorker.schedule(this)
        // Both editions: the server's settings and the rides waiting to be sent.
        ir.metromax.online.SettingsSync.schedule(this)
        SyncWorker.schedule(this)
    }
}
