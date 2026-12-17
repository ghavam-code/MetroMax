package ir.metromax.data.journal

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * What this phone recorded, waiting to be exported to the PC.
 * Mirrors the session/scan/scan_cell/mark tables of tools/metro_tools/schema.sql.
 */

object SessionMode {
    const val SURVEY = "survey"
    const val TRIP = "trip"
}

/** Types of [EventEntity]; also the "type" strings of the export format. */
object EventType {
    const val TRIP_START = "trip_start"
    const val TRIP_SUMMARY = "trip_summary"
    const val START = "start"
    const val STOP = "stop"
    const val SCREEN_ON = "screen_on"
    const val SCREEN_OFF = "screen_off"
    const val LOCATION_OFF = "location_off"
    const val LOCATION_ON = "location_on"
    const val NO_CELLS = "no_cells"
    const val CELLS_BACK = "cells_back"
    const val STALL = "stall"
    const val ARRIVED = "arrived"
    const val OFF_ROUTE = "off_route"
    const val PRE_ALARM = "pre_alarm"
    const val DESTINATION = "destination"
    const val TRIP_SET = "trip_set"
    const val TRIP_CLEARED = "trip_cleared"
    const val ASK = "ask"
    const val FEEDBACK_YES = "feedback_yes"
    const val FEEDBACK_NO = "feedback_no"
    const val FEEDBACK_CORRECTION = "feedback_correction"
    const val FEEDBACK_TIMEOUT = "feedback_timeout"
    const val ERROR = "error"

    /** The scheduled train the ride was matched to (detail: trip, delay). */
    const val TRAIN = "train"

    /** The train probably passed this station without stopping (value: seconds to the next station). */
    const val PASSED = "passed"

    /** Something the user wrote during the ride (detail: the text). */
    const val NOTE = "note"

    /** A trip's origin was ignored because the cells clearly placed the user elsewhere. */
    const val ORIGIN_IGNORED = "origin_ignored"

    /** The user started / stopped walking (value: cadence, detail: step source). */
    const val WALK_START = "walk_start"
    const val WALK_STOP = "walk_stop"

    /** Walking at a station before the destination: warned that this is not the stop. */
    const val GOT_OFF_EARLY = "got_off_early"

    /** A message the user sent in the ride chat (detail: text). */
    const val CHAT = "chat"

    /** Tracking stopped by itself: the destination was reached and the user left the metro. */
    const val AUTO_STOP = "auto_stop"

    /** Scan interval changed by the pacer (value = seconds; slower away from the metro). */
    const val SCAN_PACE = "scan_pace"

    /** Metro <-> BRT switch (detail: the new mode and the fix's accuracy). */
    const val TRANSIT_MODE = "transit_mode"

    /** The BRT engine started (detail: stations, how many located, learned cells). */
    const val BRT_READY = "brt_ready"

    /** A marked BRT station's GPS position (value = accuracy m, detail: lat/lon). */
    const val BRT_STATION_FIX = "brt_station_fix"
}

object MarkKind {
    const val ARRIVED = "arrived"
    const val CONFIRM_YES = "confirm_yes"
    const val CONFIRM_NO = "confirm_no"
}

@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey val id: String,
    val mode: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
    @ColumnInfo(name = "exported_at") val exportedAt: Long? = null,
    val exportFile: String? = null,
    val deliveredAt: Long? = null,
)

@Entity(
    tableName = "scan",
    foreignKeys = [ForeignKey(
        SessionEntity::class,
        ["id"],
        ["session_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("session_id")],
)
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val t: Long,
    val motion: String,
    @ColumnInfo(name = "motion_level") val motionLevel: Float?,
    val pressure: Float?,
    /** What the app believed at this scan - lets the PC judge the detection afterwards. */
    @ColumnInfo(name = "est_station_id") val estStationId: Int? = null,
    @ColumnInfo(name = "est_p") val estProbability: Float? = null,
    @ColumnInfo(name = "est_line_id") val estLineId: String? = null,
    /** The GPS fix of this scan (BRT; null without a recent fix). */
    @ColumnInfo(name = "gps_lat") val gpsLat: Double? = null,
    @ColumnInfo(name = "gps_lon") val gpsLon: Double? = null,
    /** Radius of 68 % confidence, metres. */
    @ColumnInfo(name = "gps_acc") val gpsAccuracy: Float? = null,
    @ColumnInfo(name = "gps_speed") val gpsSpeed: Float? = null,
    /** How old the fix was at the scan, ms. */
    @ColumnInfo(name = "gps_age") val gpsAgeMs: Long? = null,
)

@Entity(
    tableName = "scan_cell",
    foreignKeys = [ForeignKey(
        ScanEntity::class,
        ["id"],
        ["scan_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("scan_id")],
)
data class ScanCellEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "scan_id") val scanId: Long,
    val slot: Int,
    val mcc: String,
    val mnc: String,
    val rat: String,
    val registered: Boolean,
    @ColumnInfo(name = "area_code") val areaCode: Int?,
    val cid: Long?,
    val pci: Int?,
    val arfcn: Int?,
    val rsrp: Int?,
    val rsrq: Int?,
)

@Entity(
    tableName = "mark",
    foreignKeys = [ForeignKey(
        SessionEntity::class,
        ["id"],
        ["session_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("session_id")],
)
data class MarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val t: Long,
    @ColumnInfo(name = "station_id") val stationId: Int,
    val kind: String,
    /** Line (platform) selected while marking; interchanges have one platform per line. */
    @ColumnInfo(name = "line_id") val lineId: String? = null,
)

/**
 * Everything that happened during a session besides the scans (app state, alarms,
 * the user's answers). Useful even where no cell was heard at all.
 */
@Entity(
    tableName = "event",
    foreignKeys = [ForeignKey(
        SessionEntity::class,
        ["id"],
        ["session_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("session_id")],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val t: Long,
    /** One of [EventType]. */
    val type: String,
    @ColumnInfo(name = "station_id") val stationId: Int? = null,
    @ColumnInfo(name = "line_id") val lineId: String? = null,
    val value: Double? = null,
    val detail: String? = null,
)

/**
 * Serving cell heard at a BRT station while the GPS placed the phone there (standing, precise
 * fix). Learned on this phone so the cells can stand in when the GPS is lost; kept when the
 * recordings are exported and deleted.
 */
@Entity(tableName = "learned_cell", primaryKeys = ["mcc", "mnc", "rat", "cid", "station_id"])
data class LearnedCellEntity(
    val mcc: String,
    val mnc: String,
    val rat: String,
    val cid: Long,
    @ColumnInfo(name = "station_id") val stationId: Int,
    val samples: Int,
    @ColumnInfo(name = "last_seen") val lastSeen: Long,
)

/** A BRT station's position as the GPS measured it when the user marked the station (running mean). */
@Entity(tableName = "learned_station")
data class LearnedStationEntity(
    @PrimaryKey @ColumnInfo(name = "station_id") val stationId: Int,
    val lat: Double,
    val lon: Double,
    val samples: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
