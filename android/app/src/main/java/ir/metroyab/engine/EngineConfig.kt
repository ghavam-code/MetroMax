package ir.metroyab.engine

/** All tuning knobs of the on-device engine in one place. */
data class EngineConfig(
    /** Log-likelihood added per verified serving cell (x its p). Two SIMs agreeing double it. */
    val servingWeight: Double = 3.0,
    /** Evidence of an unknown sector of a station's own base station, relative to a known cell. */
    val baseStationFactor: Double = 0.8,
    /** An unknown sector of ANOTHER station's base station counts from this signal up (platform-strong). */
    val otherBaseStationMinDbm: Int = -88,
    /**
     * On a trip: this long on cells that name no station, with the next planned station still not reached
     * (a hop takes about [meanHopSeconds]) - the person is told they may be riding the wrong way.
     */
    val overdueMillis: Long = 5 * 60_000L,
    /** With one SIM, the wrong-direction platform must be named this many scans in a row (two SIMs: both at once). */
    val singleSimPlatformScans: Int = 5,
    /**
     * Neighbour matches name only stations within this many metres of the last station reached (a hop is 1-3 km: a
     * neighbour match tens of km away is another place with the same channel and id). 0 = no limit.
     */
    val neighborReachM: Double = 6_000.0,
    /** ... until this long after that arrival; after a longer silence the person may be anywhere on the line again. */
    val neighborReachForMillis: Long = 12 * 60_000L,
    /** Same for (arfcn, pci) neighbour matches - much weaker, they are not unique. */
    val neighborWeight: Double = 0.8,
    /**
     * Scale a serving cell's evidence by its signal. On arrival one SIM often stays camped on
     * the previous station's fading cell for 30-45 s (first rides); its weak signal gives it away.
     */
    val signalWeighting: Boolean = true,
    /** At or above this RSRP a cell counts fully ... */
    val signalFullDbm: Int = -85,
    /** ... and at or below this one only [signalMinFactor]. */
    val signalWeakDbm: Int = -115,
    val signalMinFactor: Double = 0.25,
    /**
     * Evidence that already points at the next station in the direction of travel counts
     * this many times more (1 = off). It only reinforces cells actually heard.
     */
    val directionBias: Double = 2.0,

    /** Average time from one station to the next (measured on the first rides: ~140 s). */
    val meanHopSeconds: Double = 140.0,
    /** Chance per second of having moved on although the phone reports STILL. */
    val stillLeakPerSecond: Double = 0.002,
    /** Rate used when motion is unknown (no accelerometer data). */
    val unknownRatePerSecond: Double = 1.0 / 240,
    /** Uniform mixing per update so the filter can recover from a wrong belief. */
    val teleport: Double = 0.002,
    /** Extra weight for stations on the planned trip. */
    val pathBias: Double = 1.3,
    /** Gaps longer than this restart prediction from scratch (e.g. app was paused). */
    val maxPredictGapSeconds: Double = 120.0,

    /** Belief needed before we announce "you are at X". */
    val arrivalMinProbability: Double = 0.6,
    /** Consecutive scans the same station must win (STILL counts double). */
    val arrivalConfirmScans: Int = 2,
    /**
     * The first station of a tracking (the one the user is waiting for, so it must be right):
     * more belief, more scans, and at least [firstMinWitnesses] different known cells naming it
     * (the two SIMs usually give two) and more than any other station has.
     */
    val firstMinProbability: Double = 0.85,
    val firstConfirmScans: Int = 3,
    val firstMinWitnesses: Int = 2,
    /**
     * With a single witness (one SIM, or only one known cell) the first station waits until it
     * has led this long (STILL scans count double): ~12 steady scans.
     */
    val firstLonelyScore: Int = 24,
    /** Belief given to a station the user explicitly confirmed. */
    val pinStrength: Double = 0.9,
    /** Above this belief in the current station a trip's origin does not override it. */
    val keepPositionProbability: Double = 0.8,

    /** Ask "are you at X?" after standing still this long with an unsure estimate. */
    val confirmAfterStillMillis: Long = 12_000,
    val confirmMinProbability: Double = 0.2,
)
