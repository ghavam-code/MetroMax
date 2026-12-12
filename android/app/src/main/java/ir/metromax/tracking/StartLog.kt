package ir.metromax.tracking

/** The detail line logged when tracking starts: what the run was set up with, so a problem can be read back later. */
internal fun startLogDetail(
    mode: Any,
    appVersion: String,
    dataVersion: String?,
    knownCells: Int,
    intervalSeconds: Int,
    askFeedback: Boolean,
    batteryExempt: Boolean,
    oemConfirmed: Boolean,
    sdk: Int,
): String =
    "mode=$mode app=$appVersion data=$dataVersion known_cells=$knownCells interval=${intervalSeconds}s ask=$askFeedback " +
            "battery_exempt=$batteryExempt oem_confirmed=$oemConfirmed sdk=$sdk"
