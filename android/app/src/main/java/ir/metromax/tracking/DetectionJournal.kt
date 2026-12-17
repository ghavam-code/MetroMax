package ir.metromax.tracking

import ir.metromax.engine.detection.DetectionDecision
import ir.metromax.model.GpsFix
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.TransitMode

/** Timestamped companion to the raw scan. Existing journal readers can ignore this event. */
internal object DetectionJournal {
    const val TYPE = "detection_v1"

    /** Radio extras follow the same order as the captured observations. Missing values stay missing. */
    fun detail(
        signal: DetectionDecision, scan: RadioSnapshot, fix: GpsFix?, screenOn: Boolean,
        bus: Boolean, problem: String?,
    ): String = buildString {
        val rawOnly = bus || signal.mode == TransitMode.BRT
        append("raw_only=$rawOnly quality=${signal.quality} mode=${signal.mode} previous=${signal.previous}")
        append(" descending=${signal.descending} confirmed=${signal.confirmed} surface=${signal.surface} metro=${signal.metroScore}")
        append(" brt=${signal.busScore} known=${signal.known} strongest=${signal.strongest}")
        append(" specific=${signal.specific} slots=${signal.slots}")
        append(" screen=$screenOn bearing=${fix?.bearing} problem=$problem sims=${scan.sims.map { it.slot }}")
        append(" age_ms:rssi=")
        append(scan.cells.joinToString(",") { "${it.ageMs}:${it.rssi}" })
    }
}
