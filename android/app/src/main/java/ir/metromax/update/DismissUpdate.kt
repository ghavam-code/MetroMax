package ir.metromax.update

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Private notification action; the menu offer remains available. */
class DismissUpdate : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.getSystemService(NotificationManager::class.java).cancel(UpdateFeed.ID)
    }
}
