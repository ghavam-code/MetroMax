package ir.metroyab.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metroyab.R
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.model.MetroNetwork
import ir.metroyab.tracking.TrackingService
import ir.metroyab.ui.AlarmActivity
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.util.Permissions

/**
 * Pre-alarm ("get ready, N stops left") and the real alarm at the destination.
 * The alarm sound uses the alarm stream so it plays even when the ringer is silent.
 */
class DestinationAlarm(private val context: Context, private val onStopped: () -> Unit = {}) {
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private val autoStop = Runnable { stop() }

    var isRinging: Boolean = false
        private set

    fun preAlarm(network: MetroNetwork, destinationId: Int, stopsLeft: Int, settings: AppSettings) {
        val dest = network.stationById[destinationId]?.nameFa ?: return
        // Said plainly: a pre-alarm right at the stop before the destination was taken for the
        // arrival itself and the user got off one station early (Ahang, Nov 2026).
        val text = if (stopsLeft == 1) context.getString(R.string.prealarm_text_one, dest)
        else context.getString(R.string.prealarm_text, persianDigits(stopsLeft), dest)
        notify(context.getString(R.string.prealarm_title), text, fullScreen = false)
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.PRE_ALARM, alarm = true)
    }

    fun ring(network: MetroNetwork, destinationId: Int, settings: AppSettings) {
        val dest = network.stationById[destinationId]?.nameFa ?: return
        val title = context.getString(R.string.alarm_title, dest)
        notify(title, context.getString(R.string.alarm_text), fullScreen = true)
        isRinging = true
        if (settings.alarmSound) startSound(settings)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.ALARM, repeatFrom = 0, alarm = true)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, MAX_RING_MS)
    }

    fun stop() {
        val wasRinging = isRinging
        handler.removeCallbacks(autoStop)
        ringtone?.stop()
        ringtone = null
        Haptics.cancel(context)
        NotificationManagerCompat.from(context).cancel(Notifications.ID_ALARM)
        isRinging = false
        if (wasRinging) onStopped()
    }

    /** Plays the alarm as configured for a few seconds (settings screen "test"). */
    fun preview(settings: AppSettings) {
        if (isRinging) return
        startSound(settings)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.ALARM, alarm = true)
        handler.removeCallbacks(endPreview)
        handler.postDelayed(endPreview, PREVIEW_MS)
    }

    private val endPreview = Runnable { if (!isRinging) { ringtone?.stop(); ringtone = null } }

    private fun startSound(settings: AppSettings) {
        ringtone?.stop()
        val chosen = settings.alarmSoundUri?.let(Uri::parse)
        // A music file whose access was lost (deleted, permission revoked) falls back to the alarm sound.
        ringtone = (chosen?.let { RingtoneManager.getRingtone(context, it) } ?: RingtoneManager.getRingtone(context, Notifications.defaultAlarmUri()))
            ?.apply {
                audioAttributes = Notifications.alarmAudio
                isLooping = true
                volume = settings.alarmVolume.coerceIn(10, 100) / 100f
                play()
            }
    }

    private fun notify(title: String, text: String, fullScreen: Boolean) {
        if (!Permissions.canPostNotifications(context)) return
        val builder = NotificationCompat.Builder(context, Notifications.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(Notifications.openAppIntent(context))
            .setAutoCancel(true)
        if (fullScreen) {
            val activity = PendingIntent.getActivity(
                context, 10,
                Intent(context, AlarmActivity::class.java)
                    .putExtra(AlarmActivity.EXTRA_TITLE, title)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setFullScreenIntent(activity, true)
                .setOngoing(true)
                .addAction(0, context.getString(R.string.action_stop_alarm),
                    Notifications.serviceIntent(context, TrackingService.ACTION_STOP_ALARM, 3))
        }
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(Notifications.ID_ALARM, builder.build())
    }

    private companion object {
        const val MAX_RING_MS = 60_000L
        const val PREVIEW_MS = 5_000L
    }
}
