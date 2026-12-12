package ir.metromax.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ir.metromax.AppContainer
import ir.metromax.MetroApp
import ir.metromax.data.reference.MetroCatalog
import ir.metromax.data.reference.ReferenceData
import ir.metromax.online.BaseSettings
import ir.metromax.online.Standing
import ir.metromax.profile.Profile
import ir.metromax.session.AppSession
import ir.metromax.tracking.contract.TrackingState
import kotlinx.coroutines.flow.StateFlow

/**
 * Base of every section's view model: the shared session (metro data, profile, who this
 * phone is) and the live tracking state. A section model is created the first time its
 * section opens, so sections nobody visits cost nothing.
 */
abstract class MetroViewModel(application: Application) : AndroidViewModel(application) {
    protected val container: AppContainer = (application as MetroApp).container
    protected val session: AppSession = container.session

    val reference: StateFlow<ReferenceData?> = session.reference
    val catalog: StateFlow<MetroCatalog?> = session.catalog

    /** The server's settings (switches, minimum version), from the last copy until refreshed. */
    val serverSettings: StateFlow<BaseSettings> = container.baseSettings.settings

    /** The server's confirmed points and medals; null until the first answer. */
    val standing: StateFlow<Standing?> = container.serverStanding.standing
    val tracking: StateFlow<TrackingState> = container.tracking.state
    val profile: StateFlow<Profile> = session.profile
    val isAdmin: StateFlow<Boolean> = session.isAdmin
    val deviceId: StateFlow<String?> = session.deviceId

    fun deviceIdOrEmpty(): String = session.deviceIdOrEmpty()
}
