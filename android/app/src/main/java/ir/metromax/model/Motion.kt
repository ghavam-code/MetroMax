package ir.metromax.model

enum class MotionState { STILL, MOVING, UNKNOWN }

/**
 * @param level smoothed linear-acceleration intensity (m/s^2); recorded with every scan so
 *              the STILL/MOVING thresholds can be calibrated later from real rides.
 * @param sinceMillis when [state] last changed.
 */
data class MotionReading(val state: MotionState, val level: Float?, val sinceMillis: Long) {
    companion object {
        val Unknown = MotionReading(MotionState.UNKNOWN, null, 0L)
    }
}
