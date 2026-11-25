package ir.metromax.data.journal

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * "metromax.export.v1" - the file the phone hands to the PC.
 * Read by tools/metro_tools/intake.py; keep both sides in sync.
 */

const val EXPORT_FORMAT = "metromax.export.v1"

@Serializable
data class ExportDoc(
    val format: String = EXPORT_FORMAT,
    @SerialName("exported_at") val exportedAt: Long,
    @SerialName("app_version") val appVersion: String,
    // A default, so a file whose writer had no version (the key is then omitted) still decodes.
    @SerialName("reference_data_version") val referenceDataVersion: String? = null,
    val device: ExportDevice,
    val sessions: List<ExportSession>,
)

@Serializable
data class ExportDevice(val id: String, val model: String, val sdk: Int)

@Serializable
data class ExportSession(
    val id: String,
    val mode: String,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("ended_at") val endedAt: Long?,
    val scans: List<ExportScan>,
    val marks: List<ExportMark>,
    val events: List<ExportEvent> = emptyList(),
)

@Serializable
data class ExportScan(
    val t: Long,
    val motion: String,
    @SerialName("motion_level") val motionLevel: Float? = null,
    val pressure: Float? = null,
    val cells: List<ExportCell>,
    @SerialName("est_station_id") val estStationId: Int? = null,
    @SerialName("est_p") val estProbability: Float? = null,
    @SerialName("est_line_id") val estLineId: String? = null,
    /** Readable names next to the ids, so the file can be read without the reference data. */
    @SerialName("est_station_name") val estStationName: String? = null,
    @SerialName("est_line_name") val estLineName: String? = null,
    /** The scan's GPS fix (BRT), absent without one. */
    val gps: ExportGps? = null,
)

@Serializable
data class ExportGps(
    val lat: Double,
    val lon: Double,
    /** metres (68 % radius) */
    val acc: Float,
    /** m/s */
    val speed: Float? = null,
    /** age of the fix at the scan, ms */
    @SerialName("age_ms") val ageMs: Long? = null,
)

@Serializable
data class ExportCell(
    val slot: Int,
    val mcc: String,
    val mnc: String,
    val rat: String,
    val reg: Boolean,
    val area: Int? = null,
    val cid: Long? = null,
    val pci: Int? = null,
    val arfcn: Int? = null,
    val rsrp: Int? = null,
    val rsrq: Int? = null,
)

@Serializable
data class ExportMark(
    val t: Long,
    @SerialName("station_id") val stationId: Int,
    val kind: String,
    @SerialName("line_id") val lineId: String? = null,
    @SerialName("station_name") val stationName: String? = null,
    @SerialName("line_name") val lineName: String? = null,
)

@Serializable
data class ExportEvent(
    val t: Long,
    val type: String,
    @SerialName("station_id") val stationId: Int? = null,
    @SerialName("line_id") val lineId: String? = null,
    val value: Double? = null,
    val detail: String? = null,
    @SerialName("station_name") val stationName: String? = null,
    @SerialName("line_name") val lineName: String? = null,
)
