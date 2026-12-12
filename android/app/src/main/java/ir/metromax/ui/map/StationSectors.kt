package ir.metromax.ui.map

private const val FULL_TURN = 360f
private const val LEFT = 180f

/** Center the first colour on the left edge, giving each line an equal share of the badge. */
internal fun sectorStart(index: Int, count: Int) = LEFT + (index - 0.5f) * FULL_TURN / count
