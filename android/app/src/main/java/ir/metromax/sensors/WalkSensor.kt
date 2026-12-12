package ir.metromax.sensors


/** Where the steps come from. */
enum class StepSource {
    /** The phone's step-detector chip: nearly free on battery (newer phones). */
    HARDWARE,

    /** Step pattern found in the accelerometer by the app (phones without the chip). */
    ACCELEROMETER,
    NONE,
}

data class WalkReading(
    val walking: Boolean,
    /** Steps per minute over the last few seconds (0 when not walking). */
    val cadence: Int,
    val source: StepSource,
    /** When [walking] last changed (elapsed-realtime clock). */
    val sinceElapsed: Long = 0,
) {
    companion object {
        val None = WalkReading(false, 0, StepSource.NONE)
    }
}
