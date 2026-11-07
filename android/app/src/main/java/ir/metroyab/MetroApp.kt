package ir.metroyab

import android.app.Application
import ir.metroyab.notify.Notifications

class MetroApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        BuildExpiry.now(this)   // loads the latest time ever seen
        container = AppContainer(this)
        Notifications.createChannels(this)
    }
}
