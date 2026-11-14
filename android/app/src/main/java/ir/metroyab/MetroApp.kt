package ir.metroyab

import android.app.Application
import ir.metroyab.notify.AppTargets
import ir.metroyab.online.UploadWorker
import ir.metroyab.notify.Notifications
import ir.metroyab.tracking.TrackingService
import ir.metroyab.ui.AlarmActivity
import ir.metroyab.ui.MainActivity
import ir.metroyab.notify.AppVolume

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
        // A run that died while the alarm stream was at full leaves the phone's own level to be put back.
        AppVolume.restoreLeftover(this)
        Notifications.createChannels(this)
        // The development version sends what it collected whenever there is a network (WorkManager).
        UploadWorker.schedule(this)
    }
}
