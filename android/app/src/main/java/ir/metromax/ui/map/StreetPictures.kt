package ir.metromax.ui.map

/**
 * At most two street pictures: the one on screen and the one just replaced. A cancelled
 * render must not leave a third bitmap in memory after the city layer is switched off.
 */
internal class StreetPictures {
    var shown: BaseMap.RenderedBase? = null
        private set
    var retired: BaseMap.RenderedBase? = null
        private set
    private var epoch = 0

    fun show(next: BaseMap.RenderedBase) {
        epoch++
        if (shown === next) return
        retired?.takeIf { it !== next }?.release()
        retired = shown?.takeIf { it !== next }
        shown = next
    }

    /** Marks the pictures unused. A later [show] keeps a delayed release from freeing the new picture. */
    fun markUnused(): Int {
        epoch++
        return epoch
    }

    fun releaseIf(token: Int) {
        if (epoch == token) releaseAll()
    }

    fun releaseAll() {
        retired?.release()
        if (shown !== retired) shown?.release()
        retired = null
        shown = null
    }
}
