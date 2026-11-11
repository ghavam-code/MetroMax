package ir.metroyab.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metroyab.R
import ir.metroyab.model.MetroNetwork
import ir.metroyab.util.format.persianDigits
import ir.metroyab.util.Permissions

/**
 * Things the user must notice even with the phone in the pocket: going the wrong way,
 * location switched off, Android freezing the scans. Each replaces the previous warning.
 */
class WarningAlerts(private val context: Context) {

    fun offRoute(network: MetroNetwork, stationId: Int, expectedNextId: Int?, wrongDirection: Boolean) {
        val here = network.stationById[stationId]?.nameFa.orEmpty()
        val expected = expectedNextId?.let { network.stationById[it]?.nameFa }
        val title = context.getString(if (wrongDirection) R.string.warn_wrong_direction_title else R.string.warn_off_route_title)
        val text = buildString {
            append(context.getString(R.string.warn_off_route_text, here))
            if (expected != null) append(' ').append(context.getString(R.string.warn_expected_next, expected))
            append(' ').append(context.getString(R.string.warn_check_route))
        }
        show(title, text, Haptics.PRE_ALARM)
    }

    /** Minutes after leaving, the next station has not come and nothing here is known: maybe the wrong train. */
    fun overdue(network: MetroNetwork, expectedNextId: Int) {
        val expected = network.stationById[expectedNextId]?.nameFa.orEmpty()
        show(context.getString(R.string.warn_overdue_title), context.getString(R.string.warn_overdue_text, expected), Haptics.PRE_ALARM)
    }

    /** Walking at a station that is neither the destination nor the line change. */
    fun gotOffEarly(network: MetroNetwork, stationId: Int, destinationId: Int, stopsLeft: Int?) {
        val here = network.stationById[stationId]?.nameFa.orEmpty()
        val dest = network.stationById[destinationId]?.nameFa.orEmpty()
        val text = if (stopsLeft != null && stopsLeft > 0) context.getString(R.string.warn_got_off_text, here, dest, persianDigits(stopsLeft))
        else context.getString(R.string.warn_got_off_text_short, here, dest)
        show(context.getString(R.string.warn_got_off_title), text, Haptics.PRE_ALARM)
    }

    fun autoStopped() = show(
        context.getString(R.string.warn_auto_stop_title), context.getString(R.string.warn_auto_stop_text), Haptics.SHORT,
    )

    fun locationOff() = show(
        context.getString(R.string.warn_location_off_title), context.getString(R.string.warn_location_off_text), Haptics.SHORT,
    )

    fun scanStalled(seconds: Long) = show(
        context.getString(R.string.warn_stalled_title),
        context.getString(R.string.warn_stalled_text, persianDigits(seconds.toInt())),
        Haptics.SHORT,
    )

    fun cancel() = NotificationManagerCompat.from(context).cancel(Notifications.ID_WARNING)

    private fun show(title: String, text: String, pattern: LongArray) {
        if (!Permissions.canPostNotifications(context)) {
            Haptics.vibrate(context, pattern)
            return
        }
        val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_WARNING)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(Notifications.openAppIntent(context))
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(Notifications.ID_WARNING, notification)
    }
}
