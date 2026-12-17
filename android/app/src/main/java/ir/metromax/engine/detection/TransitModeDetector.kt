package ir.metromax.engine.detection

import ir.metromax.engine.CellKnowledge
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.TransitMode

/** Observes both networks regardless of the itinerary. Never writes to the training set. */
internal class TransitModeDetector(
    private val metro: MetroNetwork,
    bus: MetroNetwork?,
    private val knowledge: CellKnowledge,
) {
    private val surface = SurfaceEvidence(metro)
    private val road = BrtEvidence(bus)
    private val dwell = ModeTransitionPolicy()
    private var previous: TransitMode? = null
    private var changed = 0L
    private val descent = PressureTrend()

    /** A fresh street position outweighs underground radio leakage. A stale fix never votes. */
    fun observe(
        scan: RadioSnapshot, raw: GpsFix?, accepted: GpsFix?, busStop: Int?, pressure: Float? = null,
    ): DetectionDecision {
        val now = scan.timeMillis
        val quality = GpsQuality.of(raw, now, raw != null && accepted == null)
        val radio = RadioEvidence.read(scan, knowledge)
        val precise = accepted?.takeIf { quality >= GpsQuality.GOOD }
        val platform = precise?.let(surface::near)
        val anchor = radio.id?.takeIf { it in metro.stationById }
        val descending = descent.observe(now, pressure)
        val underground = (quality <= GpsQuality.WEAK || (quality == GpsQuality.FAIR && descending)) &&
            anchor != null
        val stopped = platform != null && busStop == null && surface.stopped(platform, precise)
        val outdoor = platform != null && (stopped || platform == anchor ||
            (busStop == null && (precise.speedMps ?: 0f) <= MAX_PLATFORM_SPEED))
        val metroId = when {
            outdoor -> platform
            underground -> anchor
            else -> null
        }
        val score = when {
            outdoor && platform == anchor -> DetectionConfig.FULL
            outdoor -> DetectionConfig.MEDIUM
            underground && descending -> maxOf(radio.score, DetectionConfig.STRONG)
            underground -> radio.score
            else -> 0
        }
        if (precise == null || platform != null || metroId != null) road.reset()
        val onBus = precise != null && platform == null && road.moved(busStop, precise)
        if (metroId == null) dwell.clear()
        val at = if (outdoor) precise.timeMillis else radio.measuredAt
        val metroReady = metroId != null && (dwell.accepts(metroId, at, score) || stopped)
        val mode = when {
            metroId != null -> TransitMode.METRO
            busStop != null && quality >= GpsQuality.WEAK -> TransitMode.BRT
            else -> null
        }
        val old = previous
        val confirmed = (metroReady || onBus) &&
            (old == null || old == mode || now - changed >= DetectionConfig.COOLDOWN_MS)
        if (confirmed && old != mode) {
            changed = now
            previous = mode
        }
        val busScore = when {
            onBus -> DetectionConfig.FULL
            mode == TransitMode.BRT && precise != null -> DetectionConfig.MEDIUM
            mode == TransitMode.BRT -> DetectionConfig.TENTATIVE
            else -> 0
        }
        return DetectionDecision(quality, mode, metroId ?: busStop.takeIf { mode != null },
            score, busScore, radio.known, radio.strongest, confirmed, outdoor, old, descending,
            if (metroId == anchor) radio.specific else 0, if (metroId == anchor) radio.slots else 0)
    }

    private companion object {
        const val MAX_PLATFORM_SPEED = 1.5f
    }
}
