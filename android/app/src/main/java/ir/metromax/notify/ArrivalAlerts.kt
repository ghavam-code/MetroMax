package ir.metromax.notify

import android.os.Build
import ir.metromax.tracking.contract.TrackingActions

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import ir.metromax.R
import ir.metromax.util.Permissions
import ir.metromax.data.settings.AppSettings
import ir.metromax.model.MetroNetwork
import android.media.RingtoneManager
import android.net.Uri

/** The "pop-up" shown each time a station is reached: heads-up, vibration, optional overlay. */
class ArrivalAlerts(private val context: Context, private val overlay: OverlayBanner, private val speaker: Speaker) {

    /** @param ask also ask "is this right?" with Yes/No buttons on the notification. */
    fun onArrived(
        network: MetroNetwork, stationId: Int, settings: AppSettings,
        ask: Boolean = false, lineId: String? = null,
        /** Replaces the "next station" line, e.g. the transfer instruction at an interchange. */
        instruction: String? = null,
    ) {
        val station = network.stationById[stationId] ?: return
        val lines = network.linesOf(stationId)
        val line = lineId?.let { network.lineById[it] }
        val title = if (ask) {
            line?.let { context.getString(R.string.feedback_question_line, station.nameFa, it.nameFa) }
                ?: context.getString(R.string.feedback_question, station.nameFa)
        } else context.getString(R.string.arrival_title, station.nameFa)
        // Only the station reached is shown; the next station is not (a transfer instruction still is, when there is one).
        val text = instruction.orEmpty()

        if ((settings.arrivalHeadsUp || ask) && canNotify()) {
            Notifications.post(context, Notifications.ID_ARRIVAL,
                Notifications.builder(context, Notifications.CHANNEL_ARRIVAL, title, text, timeoutMs = if (ask) ASK_TIMEOUT_MS else HEADS_UP_TIMEOUT_MS, silent = true)
                    .apply {
                        if (ask) {
                            addAction(0, context.getString(R.string.feedback_yes), feedbackIntent(stationId, true))
                            addAction(0, context.getString(R.string.feedback_no), feedbackIntent(stationId, false))
                        }
                    }
                    .apply { lines.firstOrNull()?.let { setColor(it.color.toInt()) } })
        }
        // Vibration, sound and speech follow the user's "stations" switches, whatever the notification does.
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (settings.arrivalSound) chime(settings.arrivalSoundUri, settings.arrivalVolume)
        if (settings.arrivalSpeak) speaker.say(stationId, volumePercent = settings.arrivalVolume)

        // The banner over other apps follows the "notification" switch too (owner, Nov 2026: with notifications and
        // vibration off, nothing may appear at each station). The station's name is the big line.
        if (settings.arrivalHeadsUp) {
            overlay.show(station.nameFa, text.ifEmpty { null }, lines.firstOrNull()?.color?.toInt(), titleSp = ARRIVAL_TITLE_SP)
        }
    }

    /**
     * A ground-level station about 400 m ahead. Where the passenger gets off ([getOff]: the destination or a line
     * change) it says to get ready, with the alarm's sound and volume; anywhere else it is a plain station notice
     * following the "stations" switches, like the underground ones.
     */
    fun onNear(network: MetroNetwork, stationId: Int, settings: AppSettings, getOff: Boolean) {
        val station = network.stationById[stationId] ?: return
        val title = context.getString(R.string.near_title, station.nameFa)
        if (getOff) {
            notice(network, stationId, title, context.getString(R.string.near_text), settings, Notifications.ID_NEAR,
                sound = settings.alarmSound, volumePercent = settings.alarmVolume)
        } else {
            notice(network, stationId, title, "", settings, Notifications.ID_NEAR)
        }
    }

    /** Still at the line change after a few minutes: which platform to take, once more. */
    fun onTransferReminder(network: MetroNetwork, stationId: Int, text: String, settings: AppSettings) =
        notice(network, stationId, context.getString(R.string.transfer_reminder_title), text, settings, Notifications.ID_REMINDER)

    /** A short word about the ride (not an arrival): notification, vibration, sound and the banner. */
    private fun notice(
        network: MetroNetwork, stationId: Int, title: String, text: String, settings: AppSettings, id: Int,
        sound: Boolean = settings.arrivalSound, volumePercent: Int = settings.arrivalVolume,
    ) {
        if (settings.arrivalHeadsUp && canNotify()) {
            Notifications.post(context, id,
                Notifications.builder(context, Notifications.CHANNEL_ARRIVAL, title, text, timeoutMs = HEADS_UP_TIMEOUT_MS, silent = true))
        }
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (sound) chime(settings.arrivalSoundUri, volumePercent)
        if (settings.arrivalHeadsUp) overlay.show(title, text, network.linesOf(stationId).firstOrNull()?.color?.toInt())
    }

    private val volume = AppVolume(context)

    private fun chime(uri: String?, percent: Int) {
        runCatching {
            volume.apply(percent, holdMs = 6_000L)
            val chosen = uri?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, chosen)?.apply {
                audioAttributes = Notifications.alarmAudio
                // Its own volume exists from Android 9; before that the stream volume set above decides.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) volume = AppVolume.gain(percent)
                play()
            }
        }
    }

    private fun canNotify(): Boolean = Permissions.canPostNotifications(context)

    fun cancel() = NotificationManagerCompat.from(context).cancel(Notifications.ID_ARRIVAL)

    private fun feedbackIntent(stationId: Int, correct: Boolean): PendingIntent = PendingIntent.getService(
        context, if (correct) 20 else 21,
        Intent(context, AppTargets.service)
            .setAction(TrackingActions.ACTION_FEEDBACK)
            .putExtra(TrackingActions.EXTRA_STATION, stationId)
            .putExtra(TrackingActions.EXTRA_CORRECT, correct),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val HEADS_UP_TIMEOUT_MS = 15_000L
        const val ASK_TIMEOUT_MS = 3 * 60_000L
        /** The station name on the banner, large enough to read while walking. */
        const val ARRIVAL_TITLE_SP = 34f
    }
}
