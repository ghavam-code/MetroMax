package ir.metromax.ui.map

private const val MIN_HOP_DP = 92f

/** Loading the guide and drawing its chips must agree on the first useful zoom. */
internal fun discoveryVisible(scale: Float, density: Float) =
    scale * DETAIL_DISTANCE_M >= MIN_HOP_DP * density

/** Pixel bounds shared by labels, stations and guide chips so placement can be tested without Android. */
internal data class DiscoveryBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun overlaps(other: DiscoveryBox) =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

/** Try the closest free side of the station. A crowded map is better left clear until the next zoom. */
internal fun discoverySlot(
    x: Float, y: Float, width: Float, height: Float, gap: Float,
    viewport: DiscoveryBox, obstacles: List<DiscoveryBox>,
): DiscoveryBox? {
    val left = x - width / 2
    val top = y - height / 2
    fun box(l: Float, t: Float) = DiscoveryBox(l, t, l + width, t + height)
    return listOf(
        box(left, y - gap - height), box(left, y + gap),
        box(x + gap, top), box(x - gap - width, top),
    ).firstOrNull { candidate ->
        candidate.left >= viewport.left && candidate.top >= viewport.top &&
                candidate.right <= viewport.right && candidate.bottom <= viewport.bottom &&
                obstacles.none { it.overlaps(candidate) }
    }
}
