package ir.metromax.tracking.alarm

/**
 * Separates one ringing alarm from the next. A callback posted for an older token must not
 * restart speech or the ceiling of an alarm the user has already answered.
 */
class AlarmGeneration {
    var token: Int = 0
        private set

    fun next(): Int = ++token

    fun isCurrent(value: Int): Boolean = value == token

    fun invalidate() {
        token++
    }
}
