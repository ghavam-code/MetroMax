package ir.metromax.model

/**
 * How a terminus's countdown sign sits at one station where the map's general rule (along the way the train leaves,
 * beyond the line's end or beside the line) does not suit it: the owner's choices per city ([CityMap.signPlacements]).
 */
data class SignPlacement(
    val mode: Mode,
    /** Extra distance downwards, in dp (Bimeh: clear of line 4's track). */
    val nudgeDownDp: Float = 0f,
    /** Extra distance to the right (negative: left), in dp (Bimeh: clear of the Mehrabad branch). */
    val nudgeRightDp: Float = 0f,
) {
    enum class Mode {
        /** Level, under the station (several signs stack downwards): the name stays above. */
        BELOW,

        /** Level, left of the station, pointing right (towards it). */
        LEFT,

        /** Level, beside the line (left of the way out), as the signs first were. */
        FLAT_BESIDE,

        /** Level, over the station (several signs stack upwards). */
        ABOVE,
    }
}
