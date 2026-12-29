package ir.metromax.diagnostics

/** Markdown of one snapshot, with a hard size cap so a share cannot grow without bound. */
internal object DiagnosticsReport {
    const val MAX_CHARS = 8_000

    fun markdown(now: DiagnosticsSnapshot, last: DiagnosticsSnapshot?): String {
        val text = buildString {
            appendLine("# MetroMax resource diagnostics")
            appendLine()
            appendLine("version: ${now.versionName} (${now.versionCode})")
            appendLine("report_ms: ${now.reportMs}")
            appendLine()
            appendRide("current", now)
            if (last != null) {
                appendLine()
                appendRide("last", last)
            }
        }
        return if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS)
    }

    private fun StringBuilder.appendRide(title: String, s: DiagnosticsSnapshot) {
        appendLine("## $title")
        appendLine("gps_requested: ${s.gpsRequested}")
        appendLine("gps_registered: ${s.gpsRegistered}")
        appendLine("gps_reasons: ${s.gpsReasons.joinToString()}")
        appendLine("gps_clients: ${s.gpsClients.joinToString()}")
        appendLine("gps_on_ms: ${s.gpsOnMs}")
        appendLine("gps_starts: ${s.gpsStarts}")
        appendLine("gps_stops: ${s.gpsStops}")
        appendLine("gps_fixes: ${s.gpsFixes}")
        appendLine("gps_fix_gap_ms: ${s.gpsFixGapMs ?: "-"}")
        appendLine("last_fix_age_ms: ${s.lastFixAgeMs ?: "-"}")
        appendLine("last_fix_accuracy_m: ${s.lastFixAccuracyM ?: "-"}")
        appendLine("mean_cell_gap_ms: ${s.meanCellGapMs ?: "-"}")
        appendLine("cell_scans: ${s.cellScans}")
        s.modem.forEach { (slot, m) ->
            appendLine("modem: $slot,${m.requests},${m.replies},${m.timeouts},${m.errors}")
        }
        appendLine("cell_scan_gap_ms: ${s.cellScanGapMs ?: "-"}")
        appendLine("cell_by_slot: ${s.cellBySlot.entries.joinToString { "${it.key}=${it.value}" }}")
        appendLine("trip_on: ${s.tripOn}")
        appendLine("survey_on: ${s.surveyOn}")
        appendLine("auto_log: ${s.autoLog}")
        appendLine("vehicle: ${s.vehicle}")
        appendLine("underground_hold: ${s.undergroundHold}")
        appendLine("service_ms: ${s.serviceMs}")
        appendLine("wake_held: ${s.wakeHeld}")
        appendLine("wake_ms: ${s.wakeMs}")
    }

    /** Restore the bounded local report without replacing its counters with current app defaults. */
    fun read(text: String): DiagnosticsSnapshot? {
        fun value(key: String) = text.lineSequence().firstOrNull { it.startsWith("$key:") }?.substringAfter(":")?.trim()
        val version = value("version") ?: return null
        return DiagnosticsSnapshot(
            versionName = version.substringBefore(" "),
            versionCode = version.substringAfter("(").substringBefore(")").toIntOrNull() ?: return null,
            reportMs = value("report_ms")?.toLongOrNull() ?: return null,
            gpsRequested = value("gps_requested") == "true",
            gpsRegistered = (value("gps_registered") ?: value("gps_hardware_on")) == "true",
            gpsReasons = value("gps_reasons")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            gpsClients = value("gps_clients")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            gpsOnMs = value("gps_on_ms")?.toLongOrNull() ?: 0L,
            gpsStarts = value("gps_starts")?.toIntOrNull() ?: 0,
            gpsStops = value("gps_stops")?.toIntOrNull() ?: 0,
            gpsFixes = value("gps_fixes")?.toIntOrNull() ?: 0,
            gpsFixGapMs = value("gps_fix_gap_ms")?.toLongOrNull(),
            lastFixAgeMs = value("last_fix_age_ms")?.toLongOrNull(),
            lastFixAccuracyM = value("last_fix_accuracy_m")?.toFloatOrNull(),
            meanCellGapMs = value("mean_cell_gap_ms")?.toLongOrNull(),
            cellScans = value("cell_scans")?.toIntOrNull() ?: 0,
            cellScanGapMs = value("cell_scan_gap_ms")?.toLongOrNull(),
            cellBySlot = value("cell_by_slot").orEmpty().split(",").mapNotNull { item ->
                val slot = item.trim().substringBefore("=").toIntOrNull() ?: return@mapNotNull null
                val count = item.substringAfter("=", "").toIntOrNull() ?: return@mapNotNull null
                slot to count
            }.toMap(),
            modem = text.lineSequence().takeWhile { !it.startsWith("## last") }.filter { it.startsWith("modem: ") }.mapNotNull { line ->
                val parts = line.removePrefix("modem: ").split(",").map { it.toIntOrNull() ?: return@mapNotNull null }
                if (parts.size != 5) return@mapNotNull null
                parts[0] to ModemCounts(parts[1], parts[2], parts[3], parts[4])
            }.toMap(),
            tripOn = value("trip_on") == "true",
            surveyOn = value("survey_on") == "true",
            autoLog = value("auto_log") == "true",
            vehicle = value("vehicle") ?: "none",
            undergroundHold = value("underground_hold") == "true",
            serviceMs = value("service_ms")?.toLongOrNull() ?: 0L,
            wakeHeld = value("wake_held") == "true",
            wakeMs = value("wake_ms")?.toLongOrNull() ?: 0L,
        )
    }
}
