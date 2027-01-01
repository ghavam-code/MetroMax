package ir.metromax

import android.app.Application
import android.content.Context
import ir.metromax.data.settings.AppLocale
import ir.metromax.notify.AppTargets
import ir.metromax.notify.AppVolume
import ir.metromax.notify.Notifications
import ir.metromax.online.SyncWorker
import ir.metromax.online.UploadWorker
import ir.metromax.tracking.TrackingService
import ir.metromax.ui.AlarmActivity
import ir.metromax.ui.MainActivity
import kotlinx.coroutines.launch

class MetroApp : Application() {
    internal val updates by lazy { ir.metromax.update.UpdateFeed(this) }
    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        // Where notifications lead: set here, so the notification code needs neither the ui nor the service.
        AppTargets.main = MainActivity::class.java
        AppTargets.alarm = AlarmActivity::class.java
        AppTargets.service = TrackingService::class.java
        BuildExpiry.now(this)   // loads the latest time ever seen
        ir.metromax.online.OnlineDatabase.attach(this)
        container = AppContainer(this)
        ir.metromax.diagnostics.ResourceDiagnostics.attach(this, container.appScope)
        container.recentCrashes.install()
        ir.metromax.monitoring.Monitor.attach(this, container.appScope, container.baseSettings.settings)
        // Rides recorded before the history existed are taken over before any upload can delete them.
        container.appScope.launch { container.history.ready() }
        if (BuildConfig.ADMIN_EDITION) container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            ir.metromax.data.journal.RecordingVault.migrate(ir.metromax.data.journal.RecordingFiles(this@MetroApp).dir)
        }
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
