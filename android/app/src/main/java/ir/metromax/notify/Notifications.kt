package ir.metromax.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ir.metromax.R
import ir.metromax.util.Permissions

object Notifications {
    const val CHANNEL_APPROACH = "approach"
    const val ID_WATCH_TEST = 9
    private const val TEST_TIMEOUT_MS = 30_000L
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
    const val ID_ANNOUNCEMENT = 10

    /**
     * The one way every message of the app is built (arrival, near, reminder, warning, rank, "plan again", alarm):
     * icon, title and text (long text opens out), public on the lock screen, opens the app, goes when tapped.
     * [timeoutMs] 0 = stays; [silent] = no sound of its own (the app plays its own). Add what is special
     * (actions, colour, full screen) on the result, then [post] it.
     */
    fun builder(
        context: Context,
        channel: String,
        title: String,
        text: String,
        priority: Int = NotificationCompat.PRIORITY_HIGH,
        category: String? = NotificationCompat.CATEGORY_STATUS,
        timeoutMs: Long = 0L,
        silent: Boolean = false,
    ): NotificationCompat.Builder = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_metro)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setPriority(priority)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(openAppIntent(context))
        .setAutoCancel(true)
        .apply {
            category?.let(::setCategory)
            if (timeoutMs > 0) setTimeoutAfter(timeoutMs)
            if (silent) setSilent(true)
        }

    /** Shows [builder] as notification [id] - only when the phone lets the app post (false otherwise). */
    fun post(context: Context, id: Int, builder: NotificationCompat.Builder): Boolean {
        if (!Permissions.canPostNotifications(context)) return false
        @Suppress("MissingPermission")
        return try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
            true
        } catch (error: RuntimeException) {
            Log.w("Notifications", "Failed to post $id", error)
            false
        }
    }

    /** A blocked channel must not displace the ordinary arrival notice. */
    fun alarmEnabled(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        val channel = manager.getNotificationChannel(CHANNEL_ALARM) ?: return false
        return Permissions.canPostNotifications(context) && manager.areNotificationsEnabled() &&
            channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Use the same mirrorable alarm for the trip and the watch test. */
    fun alarmBuilder(context: Context, title: String, text: String) =
        builder(context, CHANNEL_ALARM, title, text, NotificationCompat.PRIORITY_MAX,
            NotificationCompat.CATEGORY_ALARM).setOngoing(false)

    /** The sample expires independently and cannot answer a real alarm. */
    fun testWatch(context: Context): Boolean = alarmEnabled(context) && post(
        context, ID_WATCH_TEST,
        alarmBuilder(context, context.getString(R.string.watch_sample),
            context.getString(R.string.watch_sample_text)).setTimeoutAfter(TEST_TIMEOUT_MS)
    )

    /** Keep proximity independently selectable while the app handles sound and vibration. */
    private fun createApproachChannel(context: Context, manager: NotificationManager) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_APPROACH, context.getString(R.string.watch_approach),
                NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    fun createChannels(context: Context) {
        val nm = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_LIVE,
                context.getString(R.string.channel_live),
                NotificationManager.IMPORTANCE_LOW
            )
                .apply {
                    description = context.getString(R.string.channel_live_desc); setShowBadge(
                    false
                )
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ARRIVAL,
                context.getString(R.string.channel_arrival),
                NotificationManager.IMPORTANCE_HIGH
            )
                .apply {
                    description = context.getString(R.string.channel_arrival_desc)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 120, 80, 120)
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALARM,
                context.getString(R.string.channel_alarm),
                NotificationManager.IMPORTANCE_HIGH
            )
                .apply {
                    description = context.getString(R.string.channel_alarm_desc)
                    // The sound itself is played by AlarmPlayer so it can loop and use the alarm stream.
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                },
        )
        createApproachChannel(context, nm)
        createWarningChannel(context, nm)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_NEWS,
                context.getString(R.string.channel_news),
                NotificationManager.IMPORTANCE_DEFAULT
            )
                .apply { description = context.getString(R.string.channel_news_desc) },
        )
    }

    private fun createWarningChannel(context: Context, nm: NotificationManager) {
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_WARNING,
                context.getString(R.string.channel_warning),
                NotificationManager.IMPORTANCE_HIGH
            )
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

    fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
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
