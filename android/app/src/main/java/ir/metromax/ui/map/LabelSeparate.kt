package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/**
 * One visible station name while it is being separated from its neighbours, the map buttons,
 * the GPS halo and a train arrow. Pure geometry so a JVM test can cover dense areas.
 */
internal class SeparateLabel(
    val priority: Int,
    origin: Offset,
    val rotationDeg: Float,
    val plate: Rect,
    val scale: Float,
    val station: Offset,
    var hidden: Boolean = false,
) {
    private var cachedBox: Rect? = null

    var origin: Offset = origin
        set(value) {
            field = value
            cachedBox = null
        }

    fun box(): Rect = cachedBox ?: LabelScreenFit.bounds(origin, rotationDeg, plate, scale).also {
        cachedBox = it
    }
}

/**
 * Moves overlapping names apart inside [clip], then hides a low-priority name that still has
 * nowhere to go. High-priority names (selected, trip ends, current station, interchange) stay.
 */
internal object LabelSeparate {
    private const val GAP = 3f
    private const val STEPS = 4
    private const val PUSH_TRIES = 4
    private const val KEEP_PRIORITY = 3

    fun separate(labels: MutableList<SeparateLabel>, clip: Rect, blocked: List<Rect>) {
        if (labels.isEmpty()) return
        if (!anyConflict(labels, clip, blocked)) return
        val order = labels.indices.sortedByDescending { labels[it].priority }
        val kept = ArrayList<Rect>(labels.size + blocked.size)
        kept.addAll(blocked)
        for (index in order) {
            val item = labels[index]
            var box = item.box()
            if (!box.overlaps(clip) && !clip.contains(item.station)) continue
            if (free(box, kept, clip)) {
                kept += box
                continue
            }
            val placed = nudge(item, box, kept, clip)
            box = item.box()
            if (!placed && item.priority < KEEP_PRIORITY) {
                item.hidden = true
                continue
            }
            kept += box
        }
        cullLeftoverOverlaps(labels)
    }

    /** Most frames have no overlap, so the expensive nudge runs only when two names or a control meet. */
    private fun anyConflict(labels: List<SeparateLabel>, clip: Rect, blocked: List<Rect>): Boolean {
        val visible = ArrayList<Rect>(labels.size)
        for (item in labels) {
            if (item.hidden) continue
            val box = item.box()
            if (!box.overlaps(clip) && !clip.contains(item.station)) continue
            if (blocked.any { overlapsGap(box, it) }) return true
            if (visible.any { overlapsGap(box, it) }) return true
            visible += box
        }
        return false
    }

    /** After nudging, a remaining overlap hides the lower name unless it is selected, a trip end or the current station. */
    private fun cullLeftoverOverlaps(labels: MutableList<SeparateLabel>) {
        val order = labels.indices.sortedByDescending { labels[it].priority }
        val kept = ArrayList<Rect>(labels.size)
        for (index in order) {
            val item = labels[index]
            if (item.hidden) continue
            val box = item.box()
            if (kept.any { it.overlaps(box) } && item.priority < KEEP_PRIORITY + 1) {
                item.hidden = true
                continue
            }
            kept += box
        }
    }

    private fun nudge(item: SeparateLabel, start: Rect, kept: List<Rect>, clip: Rect): Boolean {
        val from = item.origin
        if (pushClear(item, start, kept, clip)) return true
        item.origin = from
        val reach = maxOf(start.width, start.height) * 0.85f + GAP
        val step = (reach / STEPS).coerceAtLeast(GAP)
        for (ring in 1..STEPS) {
            val d = step * ring
            for (dir in DIRS) {
                val candidate = from + Offset(dir.x * d, dir.y * d)
                item.origin = LabelScreenFit.fittedOrigin(
                    candidate, item.rotationDeg, item.plate, item.scale, clip, item.station
                )
                if (free(item.box(), kept, clip)) return true
            }
        }
        item.origin = from
        return false
    }

    /** A short axis push, the cheap first try that clears most near-misses. */
    private fun pushClear(item: SeparateLabel, start: Rect, kept: List<Rect>, clip: Rect): Boolean {
        var box = start
        repeat(PUSH_TRIES) {
            val hit = kept.firstOrNull { overlapsGap(box, it) } ?: return free(box, kept, clip)
            val dx = if (box.center.x >= hit.center.x) hit.right - box.left + GAP else hit.left - box.right - GAP
            val dy = if (box.center.y >= hit.center.y) hit.bottom - box.top + GAP else hit.top - box.bottom - GAP
            val shift = if (abs(dx) <= abs(dy)) Offset(dx, 0f) else Offset(0f, dy)
            item.origin = LabelScreenFit.fittedOrigin(
                item.origin + shift, item.rotationDeg, item.plate, item.scale, clip, item.station
            )
            box = item.box()
            if (free(box, kept, clip)) return true
        }
        return false
    }

    private fun free(box: Rect, kept: List<Rect>, clip: Rect): Boolean {
        if (box.left < clip.left - 0.5f || box.top < clip.top - 0.5f) return false
        if (box.right > clip.right + 0.5f || box.bottom > clip.bottom + 0.5f) return false
        return kept.none { overlapsGap(box, it) }
    }

    private fun overlapsGap(a: Rect, b: Rect): Boolean =
        a.left - GAP < b.right && b.left < a.right + GAP && a.top - GAP < b.bottom && b.top < a.bottom + GAP

    private val DIRS = arrayOf(
        Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f),
        Offset(1f, 1f), Offset(-1f, 1f), Offset(1f, -1f), Offset(-1f, -1f),
    )
}

/** View rectangle of the zoom rail and the settings button, in the map's own pixels. */
internal fun mapControlReserve(
    viewWidth: Float,
    viewHeight: Float,
    rtl: Boolean,
    padPx: Float,
    toolPx: Float,
): Rect {
    val width = toolPx + padPx * 2f
    val height = toolPx * 3f + padPx * 2f + toolPx * 0.2f
    val top = (viewHeight - height).coerceAtLeast(0f)
    return if (rtl) Rect(viewWidth - width, top, viewWidth, viewHeight)
    else Rect(0f, top, width, viewHeight)
}

/** Halo around a map mark, large enough for the pulsing GPS or "you are here" circle. */
internal fun markHaloBox(center: Offset, radius: Float): Rect =
    Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
