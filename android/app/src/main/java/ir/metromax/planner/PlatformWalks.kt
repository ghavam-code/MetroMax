package ir.metromax.planner

/** Explicit crossings only. The reviewed Basij connection is to Mahallati on corridor 103. */
internal object PlatformWalks {
    private const val BASIJ = 142
    private const val MAHALLATI_B = 105429
    private const val MAHALLATI_R = 105427

    fun endpoint(id: Int) = id == BASIJ || id == MAHALLATI_B || id == MAHALLATI_R

    /** A transfer still incurs the planner's walking distance in either direction. */
    fun approved(a: Int, b: Int): Boolean =
        (a == BASIJ && (b == MAHALLATI_B || b == MAHALLATI_R)) ||
            (b == BASIJ && (a == MAHALLATI_B || a == MAHALLATI_R))
}
