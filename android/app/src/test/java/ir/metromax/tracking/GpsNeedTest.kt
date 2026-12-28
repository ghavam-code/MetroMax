package ir.metromax.tracking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsNeedTest {
    @Test
    fun undergroundHoldBlocksRoadWatchAndTunnelBursts() {
        assertFalse(
            GpsNeed.receiverOn(
                surveyOn = false, surveyOnBrtLine = false, tripOn = true, brtRide = false,
                surfaceWanted = false, callFallback = false, observeRoad = true,
                undergroundHold = true, burstWanted = true,
            )
        )
    }

    @Test
    fun busRideSurfaceCallAndSurveyStillKeepTheReceiver() {
        assertTrue(need(brtRide = true, undergroundHold = true))
        assertTrue(need(surfaceWanted = true, undergroundHold = true))
        assertTrue(need(callFallback = true, undergroundHold = true))
        assertTrue(need(surveyOn = true, undergroundHold = true))
    }

    @Test
    fun ordinaryTripDoesNotKeepGpsJustBecauseARideIsLogged() {
        assertFalse(need(surveyOn = false, undergroundHold = true))
        assertTrue(need(surveyOn = true, undergroundHold = true))
    }

    @Test
    fun holdStartsWhenUndergroundCellsAreHeardAndEndsAtTheSurface() {
        assertTrue(GpsNeed.holdUnderground(false, tripOn = true, brtRide = false, surfaceWanted = false, undergroundHeard = true))
        assertTrue(GpsNeed.holdUnderground(true, tripOn = true, brtRide = false, surfaceWanted = false, undergroundHeard = false))
        assertFalse(GpsNeed.holdUnderground(true, tripOn = true, brtRide = false, surfaceWanted = true, undergroundHeard = false))
        assertFalse(GpsNeed.holdUnderground(true, tripOn = true, brtRide = true, surfaceWanted = false, undergroundHeard = true))
    }

    private fun need(
        surveyOn: Boolean = false,
        brtRide: Boolean = false,
        surfaceWanted: Boolean = false,
        callFallback: Boolean = false,
        undergroundHold: Boolean = false,
    ) = GpsNeed.receiverOn(
        surveyOn, false, true, brtRide, surfaceWanted, callFallback,
        observeRoad = false, undergroundHold = undergroundHold, burstWanted = false,
    )
}
