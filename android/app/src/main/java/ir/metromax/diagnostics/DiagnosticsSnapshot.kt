package ir.metromax.diagnostics

/** One reading of resource use. Coordinates, cell ids and tokens never belong here. */
data class DiagnosticsSnapshot(
    val versionName: String,
    val versionCode: Int,
    val reportMs: Long,
    val gpsRequested: Boolean,
    val gpsRegistered: Boolean,
    val gpsReasons: List<String>,
    val gpsClients: List<String>,
    val gpsOnMs: Long,
    val gpsStarts: Int,
    val gpsStops: Int,
    val gpsFixes: Int,
    val gpsFixGapMs: Long?,
    val lastFixAgeMs: Long?,
    val lastFixAccuracyM: Float?,
    val cellScans: Int,
    val cellScanGapMs: Long?,
    val cellBySlot: Map<Int, Int>,
    val tripOn: Boolean,
    val surveyOn: Boolean,
    val autoLog: Boolean,
    val vehicle: String,
    val undergroundHold: Boolean,
    val serviceMs: Long,
    val wakeHeld: Boolean,
    val wakeMs: Long,
    val meanCellGapMs: Long? = null,
    val modem: Map<Int, ModemCounts> = emptyMap(),
)

/** N scans span N-1 intervals, including irregular pauses between callbacks. */
internal fun meanScanGap(first: Long, last: Long, count: Int): Long? =
    if (count > 1 && last >= first) (last - first) / (count - 1) else null

/** Counts framework calls and callbacks, never subscription IDs or radio hardware events. */
data class ModemCounts(val requests: Int, val replies: Int, val timeouts: Int, val errors: Int)
