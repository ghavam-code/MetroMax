package ir.metromax.session

import ir.metromax.planner.GuidedWay
import ir.metromax.planner.TripCityDecision
import ir.metromax.model.City
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import ir.metromax.planner.LinkResult
import ir.metromax.planner.PlaceLinks
import ir.metromax.planner.Place
import ir.metromax.AppContainer
import ir.metromax.data.guide.GuideData
import ir.metromax.data.guide.StoryBook
import ir.metromax.data.reference.MetroCatalog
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
data class TripPlaces(val origin: Place? = null, val destination: Place? = null) {
    /** Chooses a coordinate for planning while retaining the automatic selection for the next journey. */
    fun planningOrigin(detected: Place?): Place? = origin ?: detected
}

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

    private val _catalog = MutableStateFlow<MetroCatalog?>(null)
    /** Every city's lines and stations, for the sections that do not change with the city. */
    val catalog: StateFlow<MetroCatalog?> = _catalog.asStateFlow()

    private val _guide = MutableStateFlow<GuideData?>(null)
    val guide: StateFlow<GuideData?> = _guide.asStateFlow()

    private val _stories = MutableStateFlow<StoryBook?>(null)
    val stories: StateFlow<StoryBook?> = _stories.asStateFlow()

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

    /** The walk and bus of the ride being followed (the live map draws it). */
    val guidedWay = MutableStateFlow<GuidedWay?>(null)

    /** The city question and the route-only mode belong to the trip, independently of the visible tab. */
    internal val tripCityDecision = MutableStateFlow<TripCityDecision?>(null)
    internal val offlineTripCity = MutableStateFlow<City?>(null)
    internal val tripOutsideMaps = MutableStateFlow(false)
    internal val tripOriginPickerCity = MutableStateFlow<City?>(null)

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
        scope.launch(Dispatchers.IO) {
            if (container.hasReference()) reloadReference()
        }
        scope.launch { _guide.value = runCatching { container.guide.get() }.getOrNull() }
        scope.launch { _stories.value = runCatching { container.stories.get() }.getOrNull() }
    }

    /** The city changed in Settings: the data is cut again (the sections follow [reference]). */
    suspend fun reloadReference() {
        _reference.value = container.reference.get()
        _catalog.value = container.reference.catalog()
        withContext(Dispatchers.IO) { container.retireOldReferenceDownloads() }
    }

    fun deviceIdOrEmpty(): String = deviceId.value.orEmpty()

    fun updateProfile(transform: (Profile) -> Profile) {
        scope.launch { container.profile.update(transform) }
    }
}
