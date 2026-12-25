package ir.metromax.ui.map

import androidx.compose.ui.geometry.Rect
import kotlin.math.floor

/**
 * Nearby name boxes only. A dense map used to compare every plate with every other plate on
 * each placement; this grid keeps those checks among neighbours.
 */
internal class LabelGrid(private val cell: Float = CELL) {
    private val buckets = HashMap<Long, ArrayList<Rect>>()

    fun add(box: Rect) {
        forEachCell(box) { key ->
            buckets.getOrPut(key) { ArrayList(4) }.add(box)
        }
    }

    fun hits(box: Rect, gap: Float = 0f): Boolean {
        val probe = if (gap == 0f) box else Rect(
            box.left - gap, box.top - gap, box.right + gap, box.bottom + gap
        )
        var hit = false
        forEachCell(probe) { key ->
            val list = buckets[key] ?: return@forEachCell
            for (other in list) {
                if (overlaps(probe, other, 0f)) {
                    hit = true
                    return@forEachCell
                }
            }
        }
        return hit
    }

    fun firstHit(box: Rect, gap: Float): Rect? {
        val probe = Rect(box.left - gap, box.top - gap, box.right + gap, box.bottom + gap)
        var found: Rect? = null
        forEachCell(probe) { key ->
            if (found != null) return@forEachCell
            val list = buckets[key] ?: return@forEachCell
            for (other in list) {
                if (overlaps(probe, other, 0f)) {
                    found = other
                    return@forEachCell
                }
            }
        }
        return found
    }

    private fun forEachCell(box: Rect, block: (Long) -> Unit) {
        val x0 = cellOf(box.left)
        val x1 = cellOf(box.right)
        val y0 = cellOf(box.top)
        val y1 = cellOf(box.bottom)
        for (x in x0..x1) {
            for (y in y0..y1) {
                block(key(x, y))
            }
        }
    }

    private fun cellOf(v: Float): Int = floor(v / cell).toInt()

    private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) xor (y.toLong() and 0xFFFFFFFFL)

    companion object {
        private const val CELL = 72f

        fun overlaps(a: Rect, b: Rect, gap: Float): Boolean =
            a.left - gap < b.right && b.left < a.right + gap &&
                a.top - gap < b.bottom && b.top < a.bottom + gap
    }
}
