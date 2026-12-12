package ir.metromax.ui.trip

import ir.metromax.model.distanceM
import ir.metromax.planner.Leg
import ir.metromax.planner.Place

private const val MIN_WALK_METERS = 50
private const val MAX_WALK_METERS = 2_000
private const val WALK_METERS_PER_SECOND = 1.25

/** Shows a short approach to a manually selected start without changing the route between stations. */
internal fun walkToSelectedOrigin(position: Place, boarding: Place): Leg.Walk? {
    val distance = distanceM(position.lat, position.lon, boarding.lat, boarding.lon)
    if (distance <= MIN_WALK_METERS || distance > MAX_WALK_METERS) return null
    return Leg.Walk(
        position.name,
        boarding.name,
        distance.toInt(),
        (distance / WALK_METERS_PER_SECOND).toInt()
    )
}
