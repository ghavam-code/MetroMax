package ir.metroyab.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metroyab.R
import ir.metroyab.util.Permissions
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.model.MetroNetwork
import ir.metroyab.tracking.TrackingService

/** The "pop-up" shown each time a station is reached: heads-up, vibration, optional overlay. */
class ArrivalAlerts(private val context: Context, private val overlay: OverlayBanner) {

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
                .apply { if (!settings.arrivalVibrate) setSilent(true) }
                .build()
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(Notifications.ID_ARRIVAL, notification)
        } else if (settings.arrivalVibrate) {
            Haptics.vibrate(context, Haptics.SHORT)
        }

        if (settings.arrivalOverlay) {
            overlay.show(station.nameFa, text, lines.firstOrNull()?.color?.toInt())
        }
    }

    private fun canNotify(): Boolean = Permissions.canPostNotifications(context)

    fun cancel() = NotificationManagerCompat.from(context).cancel(Notifications.ID_ARRIVAL)

    private fun feedbackIntent(stationId: Int, correct: Boolean): PendingIntent = PendingIntent.getService(
        context, if (correct) 20 else 21,
        Intent(context, TrackingService::class.java)
            .setAction(TrackingService.ACTION_FEEDBACK)
            .putExtra(TrackingService.EXTRA_STATION, stationId)
            .putExtra(TrackingService.EXTRA_CORRECT, correct),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val HEADS_UP_TIMEOUT_MS = 15_000L
        const val ASK_TIMEOUT_MS = 3 * 60_000L
    }
}
