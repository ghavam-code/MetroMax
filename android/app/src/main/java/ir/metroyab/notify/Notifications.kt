package ir.metroyab.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import ir.metroyab.R
import android.app.Notification

object Notifications {
    const val CHANNEL_LIVE = "live"
    const val CHANNEL_ARRIVAL = "arrival"
    const val CHANNEL_ALARM = "alarm"
    const val CHANNEL_WARNING = "warning"
    const val CHANNEL_NEWS = "news"

    const val ID_LIVE = 1
    const val ID_ARRIVAL = 2
    const val ID_ALARM = 3
    const val ID_WARNING = 4
    const val ID_NEAR = 6
    const val ID_REMINDER = 7
    const val ID_RANK = 8

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LIVE, context.getString(R.string.channel_live), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.channel_live_desc); setShowBadge(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ARRIVAL, context.getString(R.string.channel_arrival), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = context.getString(R.string.channel_arrival_desc)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 120, 80, 120)
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALARM, context.getString(R.string.channel_alarm), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = context.getString(R.string.channel_alarm_desc)
                    // The sound itself is played by AlarmPlayer so it can loop and use the alarm stream.
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                },
        )
        createWarningChannel(context, nm)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NEWS, context.getString(R.string.channel_news), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_news_desc) },
        )
    }

    private fun createWarningChannel(context: Context, nm: NotificationManager) {
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WARNING, context.getString(R.string.channel_warning), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = context.getString(R.string.channel_warning_desc)
                    enableVibration(true)
                    vibrationPattern = Haptics.PRE_ALARM
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
        )
    }

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, AppTargets.main).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        context, requestCode,
        Intent(context, AppTargets.service).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    val speechAudio: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    val alarmAudio: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun defaultAlarmUri() = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
}
