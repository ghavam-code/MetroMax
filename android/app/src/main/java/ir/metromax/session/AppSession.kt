package ir.metromax.session

import android.util.Log
import ir.metromax.AppContainer
import ir.metromax.BuildConfig
import ir.metromax.data.guide.GuideData
import ir.metromax.data.guide.StoryBook
import ir.metromax.data.settings.LocaleManagerException
import ir.metromax.data.settings.LocaleMirrorException
import ir.metromax.data.reference.MetroCatalog
import ir.metromax.data.reference.ReferenceData
import ir.metromax.planner.LinkResult
import ir.metromax.planner.PlaceLinkResolve
import ir.metromax.planner.PlaceLinks
import ir.metromax.profile.AdminAccess
import ir.metromax.profile.Profile
import ir.metromax.wallet.UserCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    // Offline Debug can exercise ride features without a server-issued subscription.
    val profile: StateFlow<Profile> = container.profile.profile
        .stateIn(scope, SharingStarted.Eagerly, Profile())
    val isAdmin: StateFlow<Boolean> = deviceId.map { AdminAccess.isAdmin(it) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** This person's numeric code (user id): customers pay them by it, at a stall or a shop. */
    val userCode: StateFlow<String?> = deviceId.map { it?.let(UserCode::forDevice) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Invite code from a link the app was opened with, to fill the profile's field. */
    val pendingInvite = MutableStateFlow<String?>(null)

    /** Process-wide trip state survives navigation between Live and Trip. */
    internal val tripSession = TripSession()

    /** The place in [text] (a link, shared text or coordinates); short links are followed first. */
    suspend fun placeFrom(text: String): LinkResult.Found? = when (val r = PlaceLinks.parse(text)) {
        is LinkResult.Found -> r
        is LinkResult.Short -> withContext(Dispatchers.IO) { PlaceLinkResolve.resolve(r.url) }
        LinkResult.None -> null
    }

    init {
        scope.launch {
            // Language migration must see the DataStore before the install id is written.
            _deviceId.value = SessionStart.loadDeviceId(
                migrate = {
                    container.preparePlatformAssets()
                    container.settings.migrate()
                },
                deviceId = { container.settings.deviceId() },
                languageApplyFailure = { it is LocaleMirrorException || it is LocaleManagerException },
                onLanguageApplyFailure = {
                    Log.w("AppSession", "Language apply failed at start: " + it.javaClass.simpleName)
                },
            )
        }
        scope.launch(Dispatchers.IO) {
            if (container.hasReference()) reloadReference()
        }
    }

    /** The repository serializes concurrent search and map requests and caches the parsed guide. */
    fun ensureGuide() {
        if (_guide.value != null) return
        scope.launch {
            try {
                _guide.value = container.guide.get()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("AppSession", "Guide load failed", error)
            }
        }
    }

    fun ensureStories() {
        if (_stories.value != null) return
        scope.launch { _stories.value = runCatching { container.stories.get() }.getOrNull() }
    }

    /** The city changed in Settings: the data is cut again (the sections follow [reference]). */
    suspend fun reloadReference() {
        val ready = container.reference.get()
        if (!ir.metromax.BuildConfig.DEBUG) container.settings.applyLegacyBrtIds()
        _catalog.value = container.reference.catalog()
        withContext(Dispatchers.IO) { container.retireOldReferenceDownloads() }
        // Publishing dismisses activation and cancels its coroutine. Finish setup first.
        _reference.value = ready
    }

    fun deviceIdOrEmpty(): String = deviceId.value.orEmpty()

    /** Return after local persistence so navigation never hides a failed write. */
    suspend fun savePersonalName(first: String, last: String) {
        container.profile.update { it.copy(firstName = first, lastName = last) }
        container.syncSoon()
    }

    fun updateProfile(transform: (Profile) -> Profile) {
        scope.launch {
            container.profile.update(transform)
            container.syncSoon()
        }
    }
}
