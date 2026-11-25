package ir.metromax.tracking

import android.content.Context
import ir.metromax.data.reference.ReferenceData
import ir.metromax.data.settings.AppSettings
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

    /** The engine whose mode is active (metro, or BRT while the arbiter says so). */
    fun activeEngine(): TrackingEngine?

    /** The engine whose network has the station (metro or BRT). */
    fun engineOf(stationId: Int): TrackingEngine?

    /** Re-posts the live notification if what it shows changed. */
    fun refreshNotification()
}
