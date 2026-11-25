package ir.metromax.session

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import ir.metromax.planner.LinkResult
import ir.metromax.planner.PlaceLinks
import ir.metromax.planner.Place
import ir.metromax.AppContainer
import ir.metromax.data.guide.GuideData
import ir.metromax.data.reference.ReferenceData
import ir.metromax.profile.AdminAccess
import ir.metromax.profile.Profile
import ir.metromax.wallet.UserCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The two ends of the trip being planned; either may be a station or any point. */
data class TripPlaces(val origin: Place? = null, val destination: Place? = null)

/**
 * What every section shares: who this phone is, the metro data and the profile. Loaded once
 * per process (on first use) instead of once per section, so a section's own view model only
 * holds what that section needs and can be added or removed without touching the others.
 */
class AppSession(private val container: AppContainer) {
    private val scope = container.appScope

    private val _deviceId = MutableStateFlow<String?>(null)
    val deviceId: StateFlow<String?> = _deviceId.asStateFlow()

    private val _reference = MutableStateFlow<ReferenceData?>(null)
    val reference: StateFlow<ReferenceData?> = _reference.asStateFlow()

    private val _guide = MutableStateFlow<GuideData?>(null)
    val guide: StateFlow<GuideData?> = _guide.asStateFlow()

    val profile: StateFlow<Profile> = container.profile.profile
        .stateIn(scope, SharingStarted.Eagerly, Profile())
    val isAdmin: StateFlow<Boolean> = deviceId.map { AdminAccess.isAdmin(it) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** This person's numeric code (user id): customers pay them by it, at a stall or a shop. */
    val userCode: StateFlow<String?> = deviceId.map { it?.let(UserCode::forDevice) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Invite code from a link the app was opened with, to fill the profile's field. */
    val pendingInvite = MutableStateFlow<String?>(null)

    /** The trip's origin and destination: set in the trip section, or from a place shared by another app. */
    val tripPlaces = MutableStateFlow(TripPlaces())

    /** A place that came in from another app and waits for "origin or destination?". */
    val sharedPlace = MutableStateFlow<LinkResult.Found?>(null)

    /** The last shared text held no place we could read (shown once). */
    val linkFailed = MutableStateFlow(false)

    /** The place in [text] (a link, shared text or coordinates); short links are followed first. */
    suspend fun placeFrom(text: String): LinkResult.Found? = when (val r = PlaceLinks.parse(text)) {
        is LinkResult.Found -> r
        is LinkResult.Short -> withContext(Dispatchers.IO) { PlaceLinks.resolve(r.url) }
        LinkResult.None -> null
    }

    init {
        scope.launch { container.settings.migrate() }
        scope.launch { _deviceId.value = container.settings.deviceId() }
        scope.launch { _reference.value = container.reference.get() }
        scope.launch { _guide.value = runCatching { container.guide.get() }.getOrNull() }
    }

    /** The city changed in Settings: the data is cut again (the sections follow [reference]). */
    suspend fun reloadReference() { _reference.value = container.reference.get() }

    fun deviceIdOrEmpty(): String = deviceId.value.orEmpty()

    fun updateProfile(transform: (Profile) -> Profile) {
        scope.launch { container.profile.update(transform) }
    }
}
