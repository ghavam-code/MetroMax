package ir.metroyab.data.journal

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
)

@Entity(
    tableName = "scan",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["session_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("session_id")],
)
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val t: Long,
    val motion: String,
    @ColumnInfo(name = "motion_level") val motionLevel: Float?,
    val pressure: Float?,
)

@Entity(
    tableName = "scan_cell",
    foreignKeys = [ForeignKey(ScanEntity::class, ["id"], ["scan_id"], onDelete = ForeignKey.CASCADE)],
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
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["session_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("session_id")],
)
data class MarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: String,
    val t: Long,
    @ColumnInfo(name = "station_id") val stationId: Int,
    val kind: String,
)
