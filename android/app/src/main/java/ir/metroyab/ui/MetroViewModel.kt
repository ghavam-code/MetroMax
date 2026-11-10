package ir.metroyab.ui

import ir.metroyab.tracking.contract.TrackingState
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ir.metroyab.AppContainer
import ir.metroyab.MetroApp
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.profile.Profile
import ir.metroyab.session.AppSession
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
    val tracking: StateFlow<TrackingState> = container.tracking.state
    val profile: StateFlow<Profile> = session.profile
    val isAdmin: StateFlow<Boolean> = session.isAdmin
    val deviceId: StateFlow<String?> = session.deviceId

    fun deviceIdOrEmpty(): String = session.deviceIdOrEmpty()
}
