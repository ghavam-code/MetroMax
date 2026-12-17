package ir.metromax.engine.detection

import ir.metromax.engine.PlatformApproach
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import ir.metromax.model.distanceM

/** A parallel bus lane must not displace a train at a known surface platform. */
internal class SurfaceEvidence(network: MetroNetwork) {
    private val outdoor = network.routes.flatMap { it.surfaceStationIds }.toSet()
    private val platforms = network.stations.filter {
        (it.surface || it.id in outdoor) && it.lat != null && it.lon != null
    }

    private val approach = PlatformApproach(requireBraking = true)

    /** Require observed deceleration for an independent GPS vote away from bus stops. */
    fun stopped(id: Int, fix: GpsFix): Boolean {
        val station = platforms.first { it.id == id }
        val distance = distanceM(fix.lat, fix.lon, station.lat!!, station.lon!!)
        return approach.reached(id, distance, fix)
    }

    /** Returns the closest platform inside the uncertainty gate. */
    fun near(fix: GpsFix): Int? = platforms.map { station ->
        station.id to distanceM(fix.lat, fix.lon, station.lat!!, station.lon!!)
    }.minByOrNull { it.second }?.takeIf { it.second <= DetectionConfig.PLATFORM_M }?.first
}
