package ir.metromax.notify

/** Proximity can still be detected; only get-off stops produce a notice, and never the generic approaching text. */
internal object NearNotice {
    enum class Kind { DESTINATION, TRANSFER }

    /** A tracker destination can be a transfer when another leg follows. */
    fun finalStop(middle: Boolean, legEnd: Int?, station: Int): Boolean =
        !middle && legEnd == station

    fun kind(getOff: Boolean, destination: Boolean): Kind? = when {
        !getOff -> null
        destination -> Kind.DESTINATION
        else -> Kind.TRANSFER
    }
}
