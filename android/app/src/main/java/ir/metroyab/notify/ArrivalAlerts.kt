package ir.metroyab.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metroyab.R
import ir.metroyab.util.Permissions
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.model.MetroNetwork

/** The "pop-up" shown each time a station is reached: heads-up, vibration, optional overlay. */
class ArrivalAlerts(private val context: Context, private val overlay: OverlayBanner) {

    fun onArrived(network: MetroNetwork, stationId: Int, nextStationId: Int?, settings: AppSettings) {
        val station = network.stationById[stationId] ?: return
        val next = nextStationId?.let { network.stationById[it] }
        val lines = network.linesOf(stationId)
        val title = context.getString(R.string.arrival_title, station.nameFa)
        val text = next?.let { context.getString(R.string.live_next, it.nameFa) }
            ?: lines.joinToString(" ، ") { it.nameFa }

        if (settings.arrivalHeadsUp && canNotify()) {
            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_ARRIVAL)
                .setSmallIcon(R.drawable.ic_stat_metro)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(Notifications.openAppIntent(context))
                .setAutoCancel(true)
                .setTimeoutAfter(HEADS_UP_TIMEOUT_MS)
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

    private companion object {
        const val HEADS_UP_TIMEOUT_MS = 15_000L
    }
}
