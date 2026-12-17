package ir.metromax.engine.detection

import ir.metromax.model.TransitMode

/** Scores describe evidence strength, not calibrated probabilities. Only confirmed decisions can replan. */
data class DetectionDecision(
    val quality: GpsQuality,
    val mode: TransitMode?,
    val station: Int?,
    val metroScore: Int,
    val busScore: Int,
    val known: Int,
    val strongest: Int?,
    val confirmed: Boolean,
    val surface: Boolean,
    val previous: TransitMode?,
    val descending: Boolean,
    val specific: Int,
    val slots: Int,
)
