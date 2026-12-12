package ir.metromax.tracking

/**
 * The second word at a line change: [delayMs] after arriving at the transfer station, if the person
 * is still there, they are told once more which platform to take (people board the opposite train
 * while waiting). Armed on arrival, said once, dropped as soon as another station is reached.
 */
class TransferReminder(private val delayMs: Long = 5 * 60_000L) {
    private var station: Int? = null
    private var text: String = ""
    private var armedAt = 0L

    fun arm(stationId: Int, text: String, now: Long) {
        station = stationId
        this.text = text
        armedAt = now
    }

    /** The station and the words to say now, or null. [currentStation]: where the engine places the person. */
    fun due(currentStation: Int?, now: Long): Pair<Int, String>? {
        val at = station ?: return null
        if (currentStation != at) {
            reset(); return null
        }
        if (now - armedAt < delayMs) return null
        reset()
        return at to text
    }

    fun reset() {
        station = null
    }
}
