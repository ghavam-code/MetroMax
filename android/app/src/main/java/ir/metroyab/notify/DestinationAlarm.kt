package ir.metroyab.notify

import ir.metroyab.tracking.contract.TrackingActions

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
import ir.metroyab.util.format.persianDigits
import ir.metroyab.util.Permissions

/**
 * Pre-alarm ("get ready, N stops left") and the real alarm at the destination.
 * The alarm sound uses the alarm stream so it plays even when the ringer is silent.
 */
class DestinationAlarm(
    private val context: Context,
    private val speaker: Speaker? = null,
    private val onStopped: () -> Unit = {},
) {
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private val volume = AppVolume(context)

    var isRinging: Boolean = false
        private set

    fun preAlarm(network: MetroNetwork, destinationId: Int, stopsLeft: Int, settings: AppSettings) {
        val dest = network.stationById[destinationId]?.nameFa ?: return
        // Said plainly: a pre-alarm right at the stop before the destination was taken for the
        // arrival itself and the user got off one station early (Ahang, Nov 2026).
        val text = if (stopsLeft == 1) context.getString(R.string.prealarm_text_one, dest)
        else context.getString(R.string.prealarm_text, persianDigits(stopsLeft), dest)
        notify(context.getString(R.string.prealarm_title), text, fullScreen = false)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.PRE_ALARM, alarm = true)
    }

    /**
     * The alarm at the destination, or - with [transfer], the instruction for the line change -
     * at a station. Sound and vibration use the alarm stream, so they come through a silent ringer.
     */
    fun ring(network: MetroNetwork, destinationId: Int, settings: AppSettings, transfer: String? = null) {
        // A station the data does not know still rings: the alarm must never be silent about its own state.
        val dest = network.stationById[destinationId]?.nameFa.orEmpty()
        val title = context.getString(if (transfer != null) R.string.alarm_transfer_title else R.string.alarm_title, dest)
        val text = transfer ?: context.getString(R.string.alarm_text)
        isRinging = true
        quiz = settings.alarmQuiz
        // The notification is the way in when the phone is locked or the app may not open itself, and it
        // carries the stop button: it is posted whatever the "notification" switch says.
        notify(title, text, fullScreen = true)
        // Full screen in every state: with the screen on and unlocked a full-screen notification is only a
        // banner, so the screen is opened directly (needs "display over other apps", or the app on screen).
        openScreen(title, text)
        // At the app's own loudness, whatever the phone's volume is set to. It rings until the user answers
        // (they may be asleep), so the volume is held until [stop].
        if (settings.alarmSound || settings.alarmSpeak) volume.apply(settings.alarmVolume, holdMs = 0L)
        if (settings.alarmSound) startSound(settings)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.ALARM, repeatFrom = 0, alarm = true)
        sayAgain?.let(handler::removeCallbacks)
        sayAgain = if (settings.alarmSpeak && speaker != null) Runnable {
            speaker.say(destinationId, if (transfer != null) Speaker.Phrase.TRANSFER else Speaker.Phrase.DESTINATION, volumePercent = settings.alarmVolume)
            handler.postDelayed(sayAgain!!, SAY_EVERY_MS)
        } else null
        sayAgain?.let { handler.post(it) }
        // A hard ceiling: nobody can be asleep forever, and an unanswered alarm must not run the battery down.
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, MAX_RING_MS)
    }

    private val giveUp = Runnable { stop() }

    private var quiz = false
    private var sayAgain: Runnable? = null

    private fun openScreen(title: String, text: String) {
        runCatching {
            context.startActivity(
                Intent(context, AppTargets.alarm)
                    .putExtra(AlarmScreenArgs.TITLE, title)
                    .putExtra(AlarmScreenArgs.TEXT, text)
                    .putExtra(AlarmScreenArgs.QUIZ, quiz)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
    }

    fun stop() {
        val wasRinging = isRinging
        sayAgain?.let(handler::removeCallbacks)
        sayAgain = null
        runCatching { ringtone?.stop() }
        ringtone = null
        handler.removeCallbacks(giveUp)
        speaker?.stop()
        volume.restore()
        Haptics.cancel(context)
        NotificationManagerCompat.from(context).cancel(Notifications.ID_ALARM)
        isRinging = false
        if (wasRinging) onStopped()
    }

    /** Plays the alarm as configured for a few seconds (settings screen "test"). */
    fun preview(settings: AppSettings) {
        if (isRinging) return
        volume.apply(settings.alarmVolume, holdMs = PREVIEW_MS + 1_000L)
        startSound(settings)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.ALARM, alarm = true)
        handler.removeCallbacks(endPreview)
        handler.postDelayed(endPreview, PREVIEW_MS)
    }

    private val endPreview = Runnable { if (!isRinging) { runCatching { ringtone?.stop() }; ringtone = null } }

    private fun startSound(settings: AppSettings) {
        runCatching { ringtone?.stop() }
        val chosen = settings.alarmSoundUri?.let(Uri::parse)
        // A music file whose access was lost (deleted, permission revoked) falls back to the alarm sound.
        // Whatever goes wrong with the sound (a revoked file, no audio service), the screen and vibration still run.
        ringtone = runCatching {
            (chosen?.let { RingtoneManager.getRingtone(context, it) } ?: RingtoneManager.getRingtone(context, Notifications.defaultAlarmUri()))
                ?.apply {
                    audioAttributes = Notifications.alarmAudio
                    isLooping = true
                    volume = AppVolume.gain(settings.alarmVolume)
                    play()
                }
        }.getOrNull()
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
            .setAutoCancel(!fullScreen)
        if (fullScreen) {
            val activity = PendingIntent.getActivity(
                context, 10,
                Intent(context, AppTargets.alarm)
                    .putExtra(AlarmScreenArgs.TITLE, title)
                    .putExtra(AlarmScreenArgs.TEXT, text)
                    .putExtra(AlarmScreenArgs.QUIZ, quiz)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setFullScreenIntent(activity, true)
                .setOngoing(true)
                .addAction(0, context.getString(R.string.action_stop_alarm),
                    // With the sum on, even this button must go through it: it opens the alarm screen.
                    if (quiz) activity else Notifications.serviceIntent(context, TrackingActions.ACTION_STOP_ALARM, 3))
        }
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(Notifications.ID_ALARM, builder.build())
    }

    private companion object {
        const val SAY_EVERY_MS = 20_000L

        /** The longest an alarm rings without an answer. */
        const val MAX_RING_MS = 30 * 60_000L
        const val PREVIEW_MS = 5_000L
    }
}
