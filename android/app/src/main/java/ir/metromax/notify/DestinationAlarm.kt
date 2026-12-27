package ir.metromax.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.AppSettings
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.alarm.AlarmGeneration
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.alarm.AlarmSpec
import ir.metromax.tracking.contract.TrackingActions
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/**
 * The player of every alarm (destination, line change, wrong way - see tracking/alarm/AlarmSpec): sound, vibration,
 * voice, the full-screen screen and its notification, and the 30-minute ceiling. What an alarm is and what its
 * answers mean is decided elsewhere (AlarmSpecs, AlarmSession, AlarmAnswers). Also the pre-alarm.
 * The alarm sound uses the alarm stream so it plays even when the ringer is silent.
 */
class DestinationAlarm(
    private val raw: Context,
    private val speaker: Speaker? = null,
    /** The alarm went quiet; [gaveUp] = nobody answered within the ceiling. */
    private val onStopped: (gaveUp: Boolean) -> Unit = {},
) {
    private val context: Context get() = AppLocale.localized(raw)
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private val volume = AppVolume(context)
    private val generation = AlarmGeneration()
    private var previewSession: Int = 0

    var isRinging: Boolean = false
        private set

    fun preAlarm(network: MetroNetwork, destinationId: Int, stopsLeft: Int, settings: AppSettings) {
        val dest = network.stationById[destinationId]?.shown()?.let(::bidiIsolate) ?: return
        // Said plainly: a pre-alarm right at the stop before the destination was taken for the
        // arrival itself and the user got off one station early (Ahang, Nov 2026).
        val text = if (stopsLeft == 1) context.getString(R.string.prealarm_text_one, dest)
        else context.resources.getQuantityString(
            R.plurals.prealarm_text,
            stopsLeft,
            persianDigits(stopsLeft),
            dest,
        )
        notify(context.getString(R.string.prealarm_title), text, fullScreen = false)
        if (settings.alarmVibrate) Haptics.vibrate(context, Haptics.PRE_ALARM, alarm = true)
    }

    /** Rings [spec] with the user's alarm settings. Sound and vibration use the alarm stream (through a silent ringer). */
    fun ring(spec: AlarmSpec, settings: AppSettings) {
        val title = spec.title
        val text = spec.text
        isRinging = true
        quiz = spec.quiz
        // The notification is the way in when the phone is locked or the app may not open itself, and it
        // carries the stop button: it is posted whatever the "notification" switch says.
        if (settings.alarmNotify || settings.alarmFullScreen) {
            notify(title, text, fullScreen = settings.alarmFullScreen, ringing = true)
        }
        // Full screen in every state: with the screen on and unlocked a full-screen notification is only a
        // banner, so the screen is opened directly (needs "display over other apps", or the app on screen).
        if (settings.alarmFullScreen) openScreen(title, text)
        // At the app's own loudness, whatever the phone's volume is set to. It rings until the user answers
        // (they may be asleep), so the volume is held until [stop].
        if (settings.alarmSound || settings.alarmSpeak) volume.apply(
            settings.alarmVolume,
            holdMs = 0L
        )
        if (settings.alarmSound) startSound(settings)
        if (settings.alarmVibrate) Haptics.vibrate(
            context,
            Haptics.ALARM,
            repeatFrom = 0,
            alarm = true,
            owner = Haptics.Owner.ALARM,
        )
        sayAgain?.let(handler::removeCallbacks)
        // No recorded phrase exists for "wrong way": only the station's name is said there.
        val phrase = when (spec.kind) {
            AlarmKind.DESTINATION -> Speaker.Phrase.DESTINATION
            AlarmKind.TRANSFER -> Speaker.Phrase.TRANSFER
            AlarmKind.WRONG_WAY -> null
        }
        val token = generation.next()
        sayAgain = if (settings.alarmSpeak && speaker != null) Runnable {
            if (!generation.isCurrent(token) || !isRinging) return@Runnable
            speaker.say(spec.stationId, phrase, volumePercent = settings.alarmVolume,
                towards = spec.change?.towardsStationId ?: spec.nextTerminal, walkTo = spec.walkTo)
            if (generation.isCurrent(token) && isRinging) handler.postDelayed(sayAgain!!, SAY_EVERY_MS)
        } else null
        sayAgain?.let { handler.post(it) }
        // A hard ceiling: nobody can be asleep forever, and an unanswered alarm must not run the battery down.
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, MAX_RING_MS)
    }

    private val giveUp = Runnable { if (isRinging) stop(gaveUp = true) }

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

    fun stop(gaveUp: Boolean = false) {
        val wasRinging = isRinging
        isRinging = false
        generation.invalidate()
        // Vibration first: a later cleanup error must not leave the repeating waveform running.
        AlarmRelease.run(
            { Log.w(TAG, "Alarm cleanup step failed", it) },
            { Haptics.cancel(raw) },
            { sayAgain?.let(handler::removeCallbacks) },
            { sayAgain = null },
            { handler.removeCallbacks(giveUp) },
            { ringtone?.stop() },
            { ringtone = null },
            { speaker?.stop() },
            { volume.restore() },
            { NotificationManagerCompat.from(context).cancel(Notifications.ID_ALARM) },
            { if (wasRinging) onStopped(gaveUp) },
        )
    }

    /** Nobody answered and stations went by: a notification that opens the "plan again?" question. */
    fun notifyMissed(title: String, text: String) {
        val open = PendingIntent.getActivity(
            context, 11, Intent(context, AppTargets.alarm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        Notifications.post(
            context, Notifications.ID_ALARM,
            Notifications.builder(
                context,
                Notifications.CHANNEL_ALARM,
                title,
                text,
                category = NotificationCompat.CATEGORY_NAVIGATION
            ).setContentIntent(open)
        )
    }

    /** Plays the alarm as configured for a few seconds (settings screen "test"). */
    fun preview(settings: AppSettings) {
        if (isRinging || Haptics.currentOwner() == Haptics.Owner.ALARM) return
        volume.apply(settings.alarmVolume, holdMs = PREVIEW_MS + 1_000L)
        startSound(settings)
        if (settings.alarmVibrate && Haptics.currentOwner() != Haptics.Owner.ALARM) {
            Haptics.vibrate(
                context,
                Haptics.ALARM,
                repeatFrom = 0,
                alarm = true,
                owner = Haptics.Owner.PREVIEW,
            )
            previewSession = Haptics.currentSession()
        }
        handler.removeCallbacks(endPreview)
        handler.postDelayed(endPreview, PREVIEW_MS)
    }

    /** Leaving settings must not cancel the service's alarm or vibration. */
    fun stopPreview() {
        handler.removeCallbacks(endPreview)
        endPreview.run()
        volume.restore()
        cancelPreviewHaptics()
    }

    private val endPreview = Runnable {
        runCatching { ringtone?.stop() }; ringtone = null
        cancelPreviewHaptics()
    }

    /** Stops only a preview waveform that this instance started, never a live trip alarm. */
    private fun cancelPreviewHaptics() {
        if (Haptics.currentOwner() == Haptics.Owner.PREVIEW &&
            Haptics.currentSession() == previewSession
        ) {
            Haptics.cancel(raw, Haptics.Owner.PREVIEW)
        }
    }

    private fun startSound(settings: AppSettings) {
        runCatching { ringtone?.stop() }
        val chosen = settings.alarmSoundUri?.let(Uri::parse)
        // A music file whose access was lost (deleted, permission revoked) falls back to the alarm sound.
        // Whatever goes wrong with the sound (a revoked file, no audio service), the screen and vibration still run.
        ringtone = runCatching {
            (chosen?.let { RingtoneManager.getRingtone(context, it) }
                ?: RingtoneManager.getRingtone(context, Notifications.defaultAlarmUri()))
                ?.apply {
                    audioAttributes = Notifications.alarmAudio
                    isLooping = true
                    volume = AppVolume.gain(settings.alarmVolume)
                    play()
                }
        }.getOrNull()
    }

    private fun notify(
        title: String,
        text: String,
        fullScreen: Boolean,
        ringing: Boolean = fullScreen
    ) {
        val builder = Notifications.alarmBuilder(context, title, text)
        if (ringing) {
            val activity = PendingIntent.getActivity(
                context, 10,
                Intent(context, AppTargets.alarm)
                    .putExtra(AlarmScreenArgs.TITLE, title)
                    .putExtra(AlarmScreenArgs.TEXT, text)
                    .putExtra(AlarmScreenArgs.QUIZ, quiz)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (fullScreen) builder.setFullScreenIntent(activity, true)
            builder.setContentIntent(activity).setAutoCancel(false)
                .addAction(
                    0, context.getString(R.string.action_stop_alarm),
                    // With the sum on, even this button must go through it: it opens the alarm screen.
                    if (quiz) activity else Notifications.serviceIntent(
                        context,
                        TrackingActions.ACTION_STOP_ALARM,
                        3
                    )
                )
        }
        Notifications.post(context, Notifications.ID_ALARM, builder)
    }

    private companion object {
        const val TAG = "DestinationAlarm"
        const val SAY_EVERY_MS = 20_000L

        /** The longest an alarm rings without an answer. */
        const val MAX_RING_MS = 30 * 60_000L
        const val PREVIEW_MS = 5_000L
    }
}
