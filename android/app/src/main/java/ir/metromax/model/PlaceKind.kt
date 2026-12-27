package ir.metromax.model

/** How a trip end was chosen: a free point, a metro station, a logical BRT stop, or one physical platform. */
enum class PlaceKind { POINT, STATION, LOGICAL, PLATFORM }
