package ir.metromax.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.AppSettings
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.contract.TrackingActions
import ir.metromax.util.Permissions
import ir.metromax.data.settings.shown
import ir.metromax.util.format.bidiIsolate

/** The "pop-up" shown each time a station is reached: heads-up, vibration, optional overlay. */
class ArrivalAlerts(
    private val raw: Context,
    private val overlay: OverlayBanner,
    private val speaker: Speaker
) {
    private val context: Context get() = AppLocale.localized(raw)

    /** @param ask also ask "is this right?" with Yes/No buttons on the notification. */
    fun onArrived(
        network: MetroNetwork, stationId: Int, settings: AppSettings,
        ask: Boolean = false, lineId: String? = null,
        /** Replaces the "next station" line, e.g. the transfer instruction at an interchange. */
        instruction: String? = null,
        towards: Int? = null,
    ) {
        val station = network.stationById[stationId] ?: return
        val lines = network.linesOf(stationId)
        val line = lineId?.let { network.lineById[it] }
        // A bus stop says so: "BRT" at the far (left) end of the notice (owner, Dec 2026).
        val bus = network.isBrtStation(stationId)
        val title = if (ask) {
            line?.let {
                context.getString(
                    R.string.feedback_question_line,
                    bidiIsolate(station.shown()),
                    it.shown()
                )
            }
                ?: context.getString(R.string.feedback_question, bidiIsolate(station.shown()))
        } else context.getString(R.string.arrival_title, bidiIsolate(station.shown()))
            .let { if (bus) context.getString(R.string.arrival_title_brt, it) else it }
        // Only the station reached is shown; the next station is not (a transfer instruction still is, when there is one).
        val text = instruction ?: towards?.let { network.stationById[it] }
            ?.let { context.getString(R.string.jv_towards, it.shown()) }.orEmpty()

        if ((settings.arrivalHeadsUp || ask) && canNotify()) {
            Notifications.post(
                context, Notifications.ID_ARRIVAL,
                Notifications.builder(
                    context,
                    Notifications.CHANNEL_ARRIVAL,
                    title,
                    text,
                    timeoutMs = if (ask) ASK_TIMEOUT_MS else HEADS_UP_TIMEOUT_MS,
                    silent = true
                )
                    .apply {
                        if (ask) {
                            addAction(
                                0,
                                context.getString(R.string.feedback_yes),
                                feedbackIntent(stationId, true)
                            )
                            addAction(
                                0,
                                context.getString(R.string.feedback_no),
                                feedbackIntent(stationId, false)
                            )
                        }
                    }
                    .apply {
                        (line ?: lines.firstOrNull())?.let { setColor(it.color.toInt()) }
                    })  // one colour only: the line ridden
        }
        // Vibration, sound and speech follow the user's "stations" switches, whatever the notification does.
        if (settings.arrivalVibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (settings.arrivalSound) chime(settings.arrivalSoundUri, settings.arrivalVolume)
        if (settings.arrivalSpeak) speaker.say(stationId, volumePercent = settings.arrivalVolume, towards = towards)

        // The banner over other apps follows the "notification" switch too (owner, Nov 2026: with notifications and
        // vibration off, nothing may appear at each station). The station's name is the big line.
        if (settings.arrivalHeadsUp) {
            overlay.show(
                station.shown(),
                text.ifEmpty { null },
                lineColors(network, stationId),
                titleSp = ARRIVAL_TITLE_SP,
                badge = if (bus) BRT_BADGE else null
            )
        }
    }

    /**
     * A ground-level station about 400 m ahead. Where the passenger gets off ([getOff]: the destination or a line
     * change) it says to get ready. Intermediate stops keep only their actual arrival notice.
     */
    fun onNear(
        network: MetroNetwork,
        stationId: Int,
        settings: AppSettings,
        getOff: Boolean,
        destination: Boolean = false,
    ) {
        val kind = NearNotice.kind(getOff, destination) ?: return
        val station = network.stationById[stationId] ?: return
        val title = context.getString(
            if (kind == NearNotice.Kind.DESTINATION) R.string.near_dest_title else R.string.near_transfer_title,
            bidiIsolate(station.shown()),
        )
        notice(
            network,
            stationId,
            title,
            context.getString(R.string.near_text),
            settings,
            Notifications.ID_NEAR,
            important = true,
            sound = settings.alarmSound,
            volumePercent = settings.alarmVolume,
            vibrate = settings.alarmVibrate,
            soundUri = settings.alarmSoundUri
        )
    }

    /**
     * A phone call on the trip took the phone off the network the stations are told by (owner, Dec 2026): said once,
     * for 10 seconds, with a short vibration and no sound (the person is on the phone), whatever the station switches.
     */
    fun onCallDisrupted() {
        val title = context.getString(R.string.call_disrupted_title)
        val text = context.getString(R.string.call_disrupted_text)
        if (canNotify()) Notifications.post(
            context, Notifications.ID_NEAR,
            Notifications.builder(
                context,
                Notifications.CHANNEL_ARRIVAL,
                title,
                text,
                timeoutMs = CALL_NOTICE_MS,
                silent = true
            )
        )
        Haptics.vibrate(context, Haptics.SHORT)
        overlay.show(title, text, emptyList(), durationMs = CALL_NOTICE_MS)
    }

    /** Still at the line change after a few minutes: which platform to take, once more. */
    fun onTransferReminder(
        network: MetroNetwork,
        stationId: Int,
        text: String,
        settings: AppSettings
    ) =
        notice(
            network,
            stationId,
            context.getString(R.string.transfer_reminder_title),
            text,
            settings,
            Notifications.ID_REMINDER
        )

    /** Boarding guidance is a single instruction, never an arrival at the selected origin. */
    fun startGuide(
        network: MetroNetwork, stationId: Int, terminal: Int?, settings: AppSettings,
        walk: ir.metromax.planner.Leg.Walk?,
    ) {
        val name = network.stationById[stationId]?.shown() ?: return
        val title = if (walk != null) {
            val key = if (network.isBrtStation(stationId)) R.string.ride_walk_bus else R.string.ride_walk_rail
            context.getString(key, name, walk.meters, (walk.seconds + 59) / 60)
        } else name
        val text = if (walk != null) "" else terminal?.let { network.stationById[it] }
            ?.let { context.getString(R.string.jv_towards, it.shown()) }.orEmpty()
        notice(network, stationId, title, text, settings, Notifications.ID_REMINDER,
            vibrate = false, sound = false)
        if (settings.arrivalSpeak) speaker.say(stationId, if (walk != null) Speaker.Phrase.WALK else null,
            volumePercent = settings.arrivalVolume, towards = terminal.takeIf { walk == null })
    }

    /** A corrected route keeps the destination alarm separate from this informational notice. */
    fun onCorrection(network: MetroNetwork, stationId: Int, settings: AppSettings) {
        val station = network.stationById[stationId] ?: return
        notice(network, stationId, station.shown(), context.getString(R.string.trip_corrected_mode),
            settings, Notifications.ID_REMINDER)
    }

    /** A short word about the ride (not an arrival): notification, vibration, sound and the banner. */
    private fun notice(
        network: MetroNetwork,
        stationId: Int,
        title: String,
        text: String,
        settings: AppSettings,
        id: Int,
        important: Boolean = false,
        sound: Boolean = settings.arrivalSound,
        volumePercent: Int = settings.arrivalVolume,
        vibrate: Boolean = settings.arrivalVibrate,
        soundUri: String? = settings.arrivalSoundUri,
    ) {
        val show = RideNotices.showNear(important, settings.arrivalHeadsUp,
            settings.alarmNotify, settings.alarmFullScreen)
        if (show && canNotify()) {
            Notifications.post(
                context, id,
                Notifications.builder(
                    context,
                    if (important) Notifications.CHANNEL_APPROACH else Notifications.CHANNEL_ARRIVAL,
                    title,
                    text,
                    timeoutMs = HEADS_UP_TIMEOUT_MS,
                    silent = true
                )
            )
        }
        if (vibrate) Haptics.vibrate(context, Haptics.SHORT)
        if (sound) chime(soundUri, volumePercent)
        if (show) overlay.show(
            title, text, lineColors(network, stationId),
            badge = if (network.isBrtStation(stationId)) BRT_BADGE else null
        )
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

    private fun feedbackIntent(stationId: Int, correct: Boolean): PendingIntent =
        PendingIntent.getService(
            context, if (correct) 20 else 21,
            Intent(context, AppTargets.service)
                .setAction(TrackingActions.ACTION_FEEDBACK)
                .putExtra(TrackingActions.EXTRA_STATION, stationId)
                .putExtra(TrackingActions.EXTRA_CORRECT, correct),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** The station's lines, each its colour (an interchange's border is split between them). */
    private fun lineColors(network: MetroNetwork, stationId: Int): List<Int> =
        network.linesOf(stationId).map { it.color.toInt() }.distinct()

    private companion object {
        /** Written as is in every language: the bus system's own name. */
        const val BRT_BADGE = "BRT"
        const val CALL_NOTICE_MS = 10_000L
        const val HEADS_UP_TIMEOUT_MS = 15_000L
        const val ASK_TIMEOUT_MS = 3 * 60_000L

        /** The station name on the banner, large enough to read while walking. */
        const val ARRIVAL_TITLE_SP = 34f
    }
}
