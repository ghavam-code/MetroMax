package ir.metroyab.notify

import ir.metroyab.tracking.contract.TrackingActions

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metroyab.R
import ir.metroyab.util.Permissions
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.model.MetroNetwork
import android.media.RingtoneManager
import android.net.Uri

/** The "pop-up" shown each time a station is reached: heads-up, vibration, optional overlay. */
class ArrivalAlerts(private val context: Context, private val overlay: OverlayBanner, private val speaker: Speaker) {

    /** @param ask also ask "is this right?" with Yes/No buttons on the notification. */
    fun onArrived(
        network: MetroNetwork, stationId: Int, nextStationId: Int?, settings: AppSettings,
        ask: Boolean = false, lineId: String? = null,
        /** Replaces the "next station" line, e.g. the transfer instruction at an interchange. */
        instruction: String? = null,
    ) {
        val station = network.stationById[stationId] ?: return
        val next = nextStationId?.let { network.stationById[it] }
        val lines = network.linesOf(stationId)
        val line = lineId?.let { network.lineById[it] }
        val title = if (ask) {
            line?.let { context.getString(R.string.feedback_question_line, station.nameFa, it.nameFa) }
                ?: context.getString(R.string.feedback_question, station.nameFa)
        } else context.getString(R.string.arrival_title, station.nameFa)
        val text = instruction ?: next?.let { context.getString(R.string.live_next, it.nameFa) }
            ?: lines.joinToString(" ، ") { it.nameFa }

        if ((settings.arrivalHeadsUp || ask) && canNotify()) {
            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_ARRIVAL)
                .setSmallIcon(R.drawable.ic_stat_metro)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(Notifications.openAppIntent(context))
                .setAutoCancel(true)
                .setTimeoutAfter(if (ask) ASK_TIMEOUT_MS else HEADS_UP_TIMEOUT_MS)
                .apply {
                    if (ask) {
                        addAction(0, context.getString(R.string.feedback_yes), feedbackIntent(stationId, true))
                        addAction(0, context.getString(R.string.feedback_no), feedbackIntent(stationId, false))
                    }
                }
                .apply { lines.firstOrNull()?.let { setColor(it.color.toInt()) } }
                .setSilent(true)
                .build()
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(Notifications.ID_ARRIVAL, notification)
        }
        // Vibration, sound and speech follow the user's "stations" switches, whatever the notification does.
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (settings.arrivalSound) chime(settings.arrivalSoundUri, settings.arrivalVolume)
        if (settings.arrivalSpeak) speaker.say(stationId, volumePercent = settings.arrivalVolume)

        // Always on (no switch, no question): it shows whenever the phone allows apps to draw over others.
        overlay.show(station.nameFa, text, lines.firstOrNull()?.color?.toInt())
    }

    /** "About 500 m to the next station" - a ground-level station seen by the GPS before the cells hear it. */
    fun onNear(network: MetroNetwork, stationId: Int, settings: AppSettings) {
        val station = network.stationById[stationId] ?: return
        notice(network, stationId, context.getString(R.string.near_title, station.nameFa), context.getString(R.string.near_text), settings, Notifications.ID_NEAR)
    }

    /** Still at the line change after a few minutes: which platform to take, once more. */
    fun onTransferReminder(network: MetroNetwork, stationId: Int, text: String, settings: AppSettings) =
        notice(network, stationId, context.getString(R.string.transfer_reminder_title), text, settings, Notifications.ID_REMINDER)

    /** A short word about the ride (not an arrival): notification, vibration, sound and the banner. */
    private fun notice(network: MetroNetwork, stationId: Int, title: String, text: String, settings: AppSettings, id: Int) {
        if (settings.arrivalHeadsUp && canNotify()) {
            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_ARRIVAL)
                .setSmallIcon(R.drawable.ic_stat_metro)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(Notifications.openAppIntent(context))
                .setAutoCancel(true)
                .setTimeoutAfter(HEADS_UP_TIMEOUT_MS)
                .setSilent(true)
                .build()
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(id, notification)
        }
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (settings.arrivalSound) chime(settings.arrivalSoundUri, settings.arrivalVolume)
        overlay.show(title, text, network.linesOf(stationId).firstOrNull()?.color?.toInt())
    }

    private val volume = AppVolume(context)

    private fun chime(uri: String?, percent: Int) {
        runCatching {
            volume.apply(percent, holdMs = 6_000L)
            val chosen = uri?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, chosen)?.apply {
                audioAttributes = Notifications.alarmAudio
                volume = AppVolume.gain(percent)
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
    }
}
