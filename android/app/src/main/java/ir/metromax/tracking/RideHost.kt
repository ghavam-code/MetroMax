package ir.metromax.tracking

import ir.metromax.engine.EngineEvent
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

    /** In a phone call, or just after one: the "overdue" warning is held back (it was the call, not a wrong train). */
    val quietForCall: Boolean

    /** On a mixed way, a leg that is not the last: it warns nothing before its end (its end is a change). */
    val onMiddleLeg: Boolean

    /**
     * The trip reached [destinationId]: on a mixed way, when that is the end of a middle leg, the change is said and
     * the next leg begins; true then (no destination alarm). False at the real destination.
     */
    fun legEnded(destinationId: Int): Boolean

    /** A mark of a BRT stop while a bus is followed: the bus tracker's events; null when no bus is followed. */
    fun confirmOnBus(stationId: Int): List<EngineEvent>?
}
