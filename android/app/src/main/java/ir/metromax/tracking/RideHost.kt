package ir.metromax.tracking

import android.content.Context
import ir.metromax.data.reference.ReferenceData
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.Estimate
import ir.metromax.engine.TrackingEngine

/**
 * What the parts of a ride ([RideEvents], [RideCommands]) need to know about the running service,
 * and nothing more: they never see the service itself, so each can be read, changed and tested alone.
 */
interface RideHost {
    val context: Context
    val settings: AppSettings
    val reference: ReferenceData?

    /** Station tracking (announcements, alarms) is on. */
    val tripOn: Boolean

    /** Data is being collected on a bus line (set by the user's line choice). */
    var surveyOnBrtLine: Boolean

    /** The metro's engine (a BRT trip is followed apart, by GPS: see [currentEstimate]). */
    fun activeEngine(): TrackingEngine?

    /** Where the person is: the BRT trip's follower while one runs, else the metro's engine. */
    fun currentEstimate(): Estimate?

    /** The engine whose network has the station (null for a BRT stop). */
    fun engineOf(stationId: Int): TrackingEngine?

    /** Re-posts the live notification if what it shows changed. */
    fun refreshNotification()
}
