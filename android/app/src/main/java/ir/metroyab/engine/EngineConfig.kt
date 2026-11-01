package ir.metroyab.engine

/** All tuning knobs of the on-device engine in one place. */
data class EngineConfig(
    /** Log-likelihood added per verified serving cell (x its p). Two SIMs agreeing double it. */
    val servingWeight: Double = 3.0,
    /** Same for (arfcn, pci) neighbour matches - much weaker, they are not unique. */
    val neighborWeight: Double = 0.8,

    /** Average time from one station to the next while the train moves. */
    val meanHopSeconds: Double = 100.0,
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
    /** Belief given to a station the user explicitly confirmed. */
    val pinStrength: Double = 0.9,

    /** Ask "are you at X?" after standing still this long with an unsure estimate. */
    val confirmAfterStillMillis: Long = 12_000,
    val confirmMinProbability: Double = 0.2,
)
