package ir.metromax.engine

import ir.metromax.model.MotionState
import ir.metromax.model.RadioSnapshot

/**
 * Whether the train stands or runs, from the radio alone. The accelerometer cannot tell
 * (a standing train and a running one shake the phone alike, Nov 2026); the cells can:
 * a running train hands over between sectors and stations and its signal fades, a train
 * at a platform keeps the same serving cells at a steady level.
 *
 * MOVING: a serving cell changed, or one fell by [dropDb] within [windowMillis].
 * STILL: the same serving cells for the whole window with at most [steadyDb] spread.
 * Otherwise the previous state is kept. On the Nov 2026 ride this marked every real stop
 * (Rah Ahan 06:36:56 vs 06:36:40 seen by the user, while "arrived" fired at 06:35:41) and
 * none at the two stations the train ran through.
 */
class SignalMotion(
    private val windowMillis: Long = 20_000,
    private val dropDb: Int = 10,
    private val steadyDb: Int = 8,
    private val minScans: Int = 4,
) {
    private data class Sample(val t: Long, val cells: Map<Int, Pair<Long?, Int?>>)

    private val window = ArrayDeque<Sample>()
    var state: MotionState = MotionState.UNKNOWN
        private set

    /** When [state] last changed. */
    var sinceMillis: Long = 0
        private set

    fun update(snapshot: RadioSnapshot): MotionState {
        val now = snapshot.timeMillis
        val cells =
            snapshot.cells.filter { it.registered }.associate { it.slot to (it.cid to it.rsrp) }
        window.addLast(Sample(now, cells))
        while (window.isNotEmpty() && now - window.first().t > windowMillis) window.removeFirst()

        val changed =
            window.any { s -> (s.cells.keys + cells.keys).any { slot -> s.cells[slot]?.first != cells[slot]?.first } }
        var dropped = false
        var spread = 0
        for ((slot, cur) in cells) {
            val (cid, rsrp) = cur
            val levels =
                window.mapNotNull { s -> s.cells[slot]?.takeIf { it.first == cid }?.second }
            if (rsrp == null || levels.size < 3) continue
            spread = maxOf(spread, levels.max() - levels.min())
            if (levels.max() - rsrp >= dropDb) dropped = true
        }
        val next = when {
            cells.isEmpty() -> state
            changed || dropped -> MotionState.MOVING
            window.size >= minScans && spread <= steadyDb -> MotionState.STILL
            else -> state
        }
        if (next != state) {
            state = next
            sinceMillis = now
        }
        return state
    }

    fun reset() {
        window.clear()
        state = MotionState.UNKNOWN
        sinceMillis = 0
    }
}
