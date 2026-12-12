package ir.metromax.ui.live

/** A tracking session alone has nothing to display until a trip, a timetable or a known stop arrives. */
internal fun hasTripPanel(
    offline: Boolean,
    hasWay: Boolean,
    hasTrip: Boolean,
    hasSchedule: Boolean,
    hasPassedStops: Boolean,
): Boolean = if (offline) hasWay else hasTrip || hasSchedule || hasPassedStops
