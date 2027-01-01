package ir.metromax.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.online.VersionReminder
import ir.metromax.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/** Uses the existing connected settings worker, startup and network-change triggers. */
internal class UpdateFeed(private val app: MetroApp) {
    val offer = MutableStateFlow<UpdateInfo?>(null)
    val dialog = MutableStateFlow(false)
    private val lock = Mutex()
    private val prefs by lazy { app.getSharedPreferences("public_updates", Context.MODE_PRIVATE) }
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    fun resume() {
        if (!UpdatePolicy.enabled) return
        app.container.appScope.launch(Dispatchers.IO) {
            lock.withLock {
                val cached = prefs.getString("offer", null)?.let(UpdateInfo::parse)
                val published = app.container.baseSettings.settings.value.publishedVersion
                offer.value = cached?.takeIf { UpdatePolicy.newer(it) && it.versionName == published }
                if (cached != null && offer.value == null) {
                    clear()
                    File(app.cacheDir, "updates").listFiles()?.forEach { it.delete() }
                }
                notifyIfIdle()
            }
            if (UpdatePolicy.due(prefs.getLong("success", 0), prefs.getLong("attempt", 0), System.currentTimeMillis())) {
                app.container.baseSettings.refresh()
            }
        }
    }

    suspend fun refreshed() = lock.withLock {
        val now = System.currentTimeMillis()
        val published = app.container.baseSettings.settings.value.publishedVersion
        val changed = prefs.getString("checked_version", null) != published
        if (offer.value != null && offer.value?.versionName != published) clear()
        if (!UpdatePolicy.due(if (changed) 0L else prefs.getLong("success", 0), prefs.getLong("attempt", 0), now)) {
            notifyIfIdle()
            return@withLock
        }
        if (VersionReminder.code(published) == null) return@withLock
        prefs.edit().putLong("attempt", now).apply()
        if (!VersionReminder.below(ir.metromax.BuildConfig.VERSION_NAME, published)) {
            clear()
        } else {
            val info = AppUpdater(app).manifest() ?: return@withLock
            if (info.versionName != published || !UpdatePolicy.newer(info)) return@withLock
            prefs.edit().putString("offer", Json.encodeToString(UpdateInfo.serializer(), info)).apply()
            offer.value = info
        }
        prefs.edit().putString("checked_version", published).putLong("success", System.currentTimeMillis()).apply()
        notifyIfIdle()
    }

    private fun clear() {
        manager.cancel(ID)
        offer.value = null
        dialog.value = false
        prefs.edit().remove("offer").apply()
    }

    private fun notifyIfIdle() {
        val info = offer.value ?: return
        val state = app.container.tracking.state.value
        val settings = app.container.baseSettings.settings.value
        if (settings.requiresUpdate(true) || VersionReminder.below(ir.metromax.BuildConfig.VERSION_NAME,
                settings.minimumRunnableVersion)) {
            manager.cancel(ID)
            return
        }
        if (state.running || state.alarmRinging || state.trackingOn || state.surveyOn ||
            settings.publishedVersion != info.versionName || prefs.getInt("notified", 0) >= info.versionCode ||
            !manager.areNotificationsEnabled()) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, app.getString(R.string.update_menu),
            NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val action = PendingIntent.getActivity(app, ID, Intent(app, MainActivity::class.java)
            .setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            manager.notify(ID, NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(app.getString(R.string.update_menu))
                .setContentText(app.getString(R.string.update_available_new, info.versionName))
                .setAutoCancel(true).setContentIntent(action)
                .addAction(0, app.getString(R.string.update_download), action)
                .addAction(0, app.getString(R.string.update_later), PendingIntent.getBroadcast(
                    app, ID, Intent(app, DismissUpdate::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
            prefs.edit().putInt("notified", info.versionCode).apply()
        } catch (e: SecurityException) {
            android.util.Log.w("Update", "Notifications unavailable")
        }
    }

    companion object {
        const val ACTION = "ir.metromax.OPEN_UPDATE"
        internal const val ID = 73182
        private const val CHANNEL = "app_updates"
    }
}
