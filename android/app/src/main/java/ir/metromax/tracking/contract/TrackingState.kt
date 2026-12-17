package ir.metromax.tracking.contract

import ir.metromax.engine.Estimate
import ir.metromax.engine.TransferInstruction
import ir.metromax.model.GpsFix
import ir.metromax.model.MotionReading
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.TransitMode
import ir.metromax.schedule.ScheduleInfo
import ir.metromax.sensors.WalkReading
import ir.metromax.tracking.alarm.AlarmKind

enum class TrackingMode { TRIP, SURVEY }

/** Live state published by [TrackingService] and observed by the UI. */
data class TrackingState(
    /** The service is alive: station tracking, data collection, or both. */
    val running: Boolean = false,
    /** Station tracking (announcements, alarm, trip) is on - independent of [surveyOn]. */
    val trackingOn: Boolean = false,
    /** Data collection (marks, recording) is on - independent of [trackingOn]. */
    val surveyOn: Boolean = false,
    /** What the live notification shows: the tracking, else the data collection. */
    val mode: TrackingMode = TrackingMode.TRIP,
    /** Journal session receiving the scans (null = not recording). */
    val sessionId: String? = null,
    val estimate: Estimate = Estimate.Empty,
    val snapshot: RadioSnapshot? = null,
    val detection: ir.metromax.engine.detection.DetectionDecision? = null,
    /** Train standing/moving, from the radio (never the accelerometer); level = walking cadence. */
    val motion: MotionReading = MotionReading.Unknown,
    /** The user walking (getting on, changing lines, getting off). */
    val walk: WalkReading = WalkReading.None,
    val pressureHpa: Float? = null,
    val recordedScans: Int = 0,
    val marks: Int = 0,
    val lastMarkStationId: Int? = null,
    val alarmRinging: Boolean = false,
    /** The kind of the ringing alarm (the screen's words follow it); null when none rings. */
    val alarmKind: AlarmKind? = null,
    /** The station the ringing alarm rang at, and at a line change what to board there. */
    val alarmStationId: Int? = null,
    val alarmChange: TransferInstruction? = null,
    /** Stations the train stopped at while the alarm rang unanswered (the user was asleep), in order. */
    val overshoot: List<Int> = emptyList(),
    /** The alarm was stopped after the train had gone on: asks whether to plan the way again. */
    val missed: MissedStops? = null,
    /** How often Android froze the scans this session (screen off / battery manager). */
    val stalls: Int = 0,
    val pendingFeedback: FeedbackRequest? = null,
    /** Timetable view of the moment (train, ETAs, departures); null without a timetable. */
    val schedule: ScheduleInfo? = null,
    val hasCellData: Boolean = true,
    val problem: TrackingProblem? = null,
    /** Stations the train seems to have passed without stopping this session (newest last). */
    val passedStationIds: List<Int> = emptyList(),
    /** Notes the user wrote during this session. */
    val notes: Int = 0,
    /** Active tracker. The independent evidence is available in [detection]. */
    val transit: TransitMode = TransitMode.METRO,
    /** The receiver is on (BRT, or out of reach of the metro's cells). */
    val gpsOn: Boolean = false,
    /** The latest GPS fix while the receiver is on. */
    val gps: GpsFix? = null,
    /** The BRT stop the GPS fix is within [BRT_SNAP_M] m of (the pulsing dot of the map), and how far. */
    val brtStopId: Int? = null,
    val brtStopDistanceM: Int? = null,
    val mixedRoute: MixedRoute? = null,
)

/** [GPS_POOR]: on a BRT ride positioning has been unavailable or unreliable beyond the startup grace period (the bus is followed by GPS alone). */
enum class TrackingProblem { NO_LOCATION_PERMISSION, LOCATION_OFF, AIRPLANE, NO_CELLS, GPS_POOR }

/**
 * An alarm that was stopped with a question to follow: "plan the way again from [hereId]?". [passed] are the
 * stations that went by while it rang ([kind]: why it rang).
 */
data class MissedStops(
    val kind: AlarmKind,
    val alarmStationId: Int,
    val destinationId: Int,
    val passed: List<Int>,
    val hereId: Int?,
) {
    val atDestination: Boolean get() = kind == AlarmKind.DESTINATION
}

/** A detected station the user is asked to confirm. */
data class FeedbackRequest(val stationId: Int, val lineId: String?, val askedAt: Long)
