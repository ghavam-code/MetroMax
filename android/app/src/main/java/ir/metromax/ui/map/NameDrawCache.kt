package ir.metromax.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult

/**
 * Last placement of the visible station names. A pan that only transforms the recording
 * never asks for names again; a settle or a pad crossing reuses the cache when the window
 * and the avoided controls have not changed.
 */
internal class NameDrawCache {
    private var key: Key? = null
    private var names: List<CachedName> = emptyList()
    private var occupied: List<Rect> = emptyList()

    fun namesFor(next: Key, build: () -> Pair<List<CachedName>, List<Rect>>): Pair<List<CachedName>, List<Rect>> {
        if (key == next) return names to occupied
        val built = build()
        key = next
        names = built.first
        occupied = built.second
        return names to occupied
    }

    internal data class Key(
        val scale: Float,
        val offset: Offset,
        val clip: Rect,
        val labels: Any,
        val important: Set<Int>,
        val avoid: List<Rect>,
        val showPlaces: Boolean,
    )
}

/** One name ready to draw after collision and edge fitting. */
internal class CachedName(
    val id: Int,
    val placement: LabelPlacement,
    val layout: TextLayoutResult,
    val k: Float,
    val labelScale: Float,
    val origin: Offset,
)
