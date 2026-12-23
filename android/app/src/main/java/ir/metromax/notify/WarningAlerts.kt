package ir.metromax.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown

/**
 * Things the user must notice even with the phone in the pocket: going the wrong way,
 * location switched off, Android freezing the scans. Each replaces the previous warning.
 */
class WarningAlerts(private val raw: Context) {
    private val context: Context get() = AppLocale.localized(raw)

    fun offRoute(
        network: MetroNetwork,
        stationId: Int,
        expectedNextId: Int?,
        wrongDirection: Boolean,
        boarded: Boolean
    ) {
        val here = bidiIsolate(network.stationById[stationId]?.shown().orEmpty())
        val expected = expectedNextId?.let { network.stationById[it]?.shown() }?.let(::bidiIsolate)
        if (!boarded) {
            if (expected != null) show(context.getString(R.string.warn_platform_title),
                context.getString(R.string.warn_platform, here, expected), Haptics.PRE_ALARM)
            return
        }
        val title =
            context.getString(if (wrongDirection) R.string.warn_wrong_direction_title else R.string.warn_off_route_title)
        val text = buildString {
            append(context.getString(R.string.warn_off_route_text, here))
            if (expected != null) append(' ').append(
                context.getString(
                    R.string.warn_expected_next,
                    expected
                )
            )
            append(' ').append(context.getString(R.string.warn_check_route))
        }
        show(title, text, Haptics.PRE_ALARM)
    }

    /** Minutes after leaving, the next station has not come and nothing here is known: maybe the wrong train. */
    fun overdue(network: MetroNetwork, expectedNextId: Int) {
        val expected = bidiIsolate(network.stationById[expectedNextId]?.shown().orEmpty())
        show(
            context.getString(R.string.warn_overdue_title),
            context.getString(R.string.warn_overdue_text, expected),
            Haptics.PRE_ALARM
        )
    }

    /** Walking at a station that is neither the destination nor the line change. */
    fun gotOffEarly(network: MetroNetwork, stationId: Int, destinationId: Int, stopsLeft: Int?) {
        val here = bidiIsolate(network.stationById[stationId]?.shown().orEmpty())
        val dest = bidiIsolate(network.stationById[destinationId]?.shown().orEmpty())
        val text = if (stopsLeft != null && stopsLeft > 0) context.resources.getQuantityString(
            R.plurals.warn_got_off_text,
            stopsLeft,
            here,
            dest,
            persianDigits(stopsLeft)
        )
        else context.getString(R.string.warn_got_off_text_short, here, dest)
        show(context.getString(R.string.warn_got_off_title), text, Haptics.PRE_ALARM)
    }

    fun autoStopped() = show(
        context.getString(R.string.warn_auto_stop_title),
        context.getString(R.string.warn_auto_stop_text),
        Haptics.SHORT,
    )

    fun locationOff() = show(
        context.getString(R.string.warn_location_off_title),
        context.getString(R.string.warn_location_off_text),
        Haptics.SHORT,
    )

    fun airplane() = show(
        context.getString(R.string.warn_airplane_title),
        context.getString(R.string.warn_airplane_text),
        Haptics.SHORT,
    )

    fun scanStalled(seconds: Long) = show(
        context.getString(R.string.warn_stalled_title),
        context.resources.getQuantityString(
            R.plurals.warn_stalled_text,
            seconds.toInt(),
            persianDigits(seconds.toInt()),
        ),
        Haptics.SHORT,
    )

    fun cancel() = NotificationManagerCompat.from(context).cancel(Notifications.ID_WARNING)

    private fun show(title: String, text: String, pattern: LongArray) {
        // Without the right to post, at least the phone buzzes.
        if (!Notifications.post(
                context, Notifications.ID_WARNING,
                Notifications.builder(
                    context,
                    Notifications.CHANNEL_WARNING,
                    title,
                    text,
                    category = NotificationCompat.CATEGORY_NAVIGATION
                )
            )
        ) {
            Haptics.vibrate(context, pattern)
        }
    }
}
