package ir.metromax.notify

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.schedule.TehranClock
import ir.metromax.tracking.contract.TrackingActions
import ir.metromax.tracking.contract.TrackingMode
import ir.metromax.tracking.contract.TrackingProblem
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown
import ir.metromax.tracking.RunHealth

/**
 * The ongoing notification of the tracking service ("live" station display).
 * On Android 16+ it is a promoted Live Update with a segmented trip progress bar;
 * older versions get a normal progress bar from NotificationCompat's fallback.
 */
class LiveNotification(private val raw: Context) {
    private val context: Context get() = AppLocale.localized(raw)

    /**
     * Everything [build] shows. The service re-posts the notification only when this changes:
     * rebuilding it on every scan woke the system UI every few seconds for nothing.
     */
    fun contentKey(state: TrackingState): List<Any?> {
        val e = state.estimate
        return listOf(
            state.problem, state.hasCellData, state.mode, state.alarmRinging,
            e.stationId, e.lineId, e.nextStationId, e.stationStops,
            e.trip?.trip?.destinationId, e.trip?.stopsLeft, e.trip?.totalStops,
            state.schedule?.journey?.arriveS?.div(60),
            if (state.mode == TrackingMode.SURVEY) state.recordedScans else null,
            AppLocale.current,
        )
    }

    fun build(state: TrackingState, network: MetroNetwork?, checking: Boolean = false): Notification {
        val estimate = state.estimate
        val station = estimate.stationId?.let { network?.stationById?.get(it) }
        val next = estimate.nextStationId?.let { network?.stationById?.get(it) }
        val trip = estimate.trip
        // The colour of the line we are on (interchanges have several).
        val lineColor = estimate.stationId?.let { id ->
            network?.linesOf(id)?.let { lines ->
                lines.firstOrNull { it.id == estimate.lineId } ?: lines.firstOrNull()
            }?.color?.toInt()
        }

        val title = when {
            checking -> context.getString(R.string.health_title)
            state.problem == TrackingProblem.NO_LOCATION_PERMISSION -> context.getString(R.string.live_no_permission)
            state.problem == TrackingProblem.LOCATION_OFF -> context.getString(R.string.warn_location_off_title)
            state.problem == TrackingProblem.AIRPLANE -> context.getString(R.string.warn_airplane_title)
            station != null && !estimate.stationStops -> context.getString(
                R.string.live_passing,
                bidiIsolate(station.shown())
            )

            station != null -> context.getString(R.string.live_station, bidiIsolate(station.shown()))
            !state.hasCellData -> context.getString(R.string.live_no_cell_data)
            else -> context.getString(R.string.live_searching)
        }
        val parts = buildList {
            if (checking) {
                add(context.getString(R.string.health_running))
                return@buildList
            }
            trip?.stopsLeft?.let { left ->
                val dest = bidiIsolate(network?.stationById?.get(trip.trip.destinationId)?.shown().orEmpty())
                add(
                    context.resources.getQuantityString(
                        R.plurals.live_stops_left,
                        left,
                        persianDigits(left),
                        dest,
                    )
                )
            }
            state.schedule?.journey?.arriveS?.let {
                add(context.getString(R.string.live_eta, persianDigits(TehranClock.hhmm(it))))
            }
            if (state.mode == TrackingMode.SURVEY) {
                add(
                    context.resources.getQuantityString(
                        R.plurals.live_survey_count,
                        state.recordedScans,
                        persianDigits(state.recordedScans)
                    )
                )
            }
        }

        val builder = NotificationCompat.Builder(context, Notifications.CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(title)
            .setContentText(parts.joinToString(" • "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(parts.joinToString("\n")))
            .setOngoing(true)
            .setLocalOnly(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(Notifications.openAppIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0, context.getString(if (checking) R.string.health_stop else R.string.action_stop_tracking),
                Notifications.serviceIntent(context,
                    if (checking) RunHealth.CANCEL else TrackingActions.ACTION_STOP, 1)
            )
            .setRequestPromotedOngoing(true)
        station?.let { builder.setShortCriticalText(it.shown().take(14)) }
        lineColor?.let { builder.setColor(it) }

        val total = trip?.totalStops
        val left = trip?.stopsLeft
        if (network != null && total != null && left != null && total > 0) {
            builder.setStyle(progressStyle(network, trip.plan.map { it.lineId }, total, left))
        }
        if (state.alarmRinging) {
            builder.addAction(
                0, context.getString(R.string.action_stop_alarm),
                Notifications.serviceIntent(context, TrackingActions.ACTION_STOP_ALARM, 2)
            )
        }
        return builder.build()
    }

    /** One segment per remaining stop coloured by its line; travelled part in the first colour. */
    private fun progressStyle(
        network: MetroNetwork,
        remainingLines: List<String?>,
        total: Int,
        left: Int
    )
            : NotificationCompat.ProgressStyle {
        val colors = remainingLines.drop(1)
            .map { id -> id?.let { network.lineById[it]?.color?.toInt() } ?: GRAY }
        val segments = mutableListOf<NotificationCompat.ProgressStyle.Segment>()
        val done = total - left
        if (done > 0) segments += NotificationCompat.ProgressStyle.Segment(done)
            .setColor(colors.firstOrNull() ?: GRAY)
        colors.forEach { segments += NotificationCompat.ProgressStyle.Segment(1).setColor(it) }
        return NotificationCompat.ProgressStyle()
            .setProgressSegments(segments)
            .setProgressPoints(
                listOf(
                    NotificationCompat.ProgressStyle.Point(total).setColor(DESTINATION)
                )
            )
            .setStyledByProgress(true)
            .setProgress(done)
    }

    private companion object {
        const val GRAY = 0xFF9E9E9E.toInt()
        const val DESTINATION = 0xFF2E7D32.toInt()
    }
}
