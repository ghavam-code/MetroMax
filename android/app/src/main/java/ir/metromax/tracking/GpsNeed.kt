package ir.metromax.tracking

/**
 * Whether the satellite receiver should run after a scan. Underground metro holds the receiver off
 * so a silent tunnel does not start the BRT look-around or keep a leftover road watch alive.
 * [surveyOn] is only the owner's manual recording; an automatic admin ride log is not a survey.
 */
internal object GpsNeed {
    fun receiverOn(
        surveyOn: Boolean,
        surveyOnBrtLine: Boolean,
        tripOn: Boolean,
        brtRide: Boolean,
        surfaceWanted: Boolean,
        callFallback: Boolean,
        observeRoad: Boolean,
        undergroundHold: Boolean,
        burstWanted: Boolean,
    ): Boolean {
        if (surveyOn || surveyOnBrtLine) return true
        if (brtRide || surfaceWanted || callFallback) return true
        if (undergroundHold) return false
        if (tripOn && observeRoad) return true
        return burstWanted
    }

    /** Stay underground until a surface approach, a bus leg, or the end of the trip. */
    fun holdUnderground(
        previous: Boolean,
        tripOn: Boolean,
        brtRide: Boolean,
        surfaceWanted: Boolean,
        undergroundHeard: Boolean,
    ): Boolean {
        if (!tripOn || brtRide || surfaceWanted) return false
        return previous || undergroundHeard
    }
}
