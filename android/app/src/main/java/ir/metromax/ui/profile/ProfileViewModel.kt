package ir.metromax.ui.profile

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import ir.metromax.history.Collections
import ir.metromax.kyc.KycDoc
import ir.metromax.profile.AccountResult
import ir.metromax.profile.AccountService
import ir.metromax.profile.Invites
import ir.metromax.profile.PointsExchange
import ir.metromax.profile.ProPlan
import ir.metromax.profile.ProPlans
import ir.metromax.profile.Profile
import ir.metromax.profile.RideStats
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The profile, identity, Pro, invites and the competition. */
class ProfileViewModel(application: Application) : MetroViewModel(application) {
    internal val accountFlow = AccountFlow(viewModelScope, draft = PreferenceDraft(
        getApplication<Application>().getSharedPreferences("account_resume", Application.MODE_PRIVATE)))
    internal val login get() = container.login
    internal fun accountOwner() = container.serverAccount.userId?.toString() ?: "guest"

    val accountOnline: Boolean get() = container.account.online

    private val _stats = MutableStateFlow(RideStats())
    val stats: StateFlow<RideStats> = _stats.asStateFlow()
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    /** The station stamps and line medals of every city. */
    private val _collections = MutableStateFlow(Collections())
    val collections: StateFlow<Collections> = _collections.asStateFlow()

    /** A rank gained and not congratulated on the champions screen yet (its level), or null. */
    private val _celebrate = MutableStateFlow<Int?>(null)
    val celebrate: StateFlow<Int?> = _celebrate.asStateFlow()
    fun celebrated() {
        container.rankWatch.celebrated(); _celebrate.value = null
    }

    /** Recounts the competition points (rides, stations, data, notes, reviews, shops). */
    fun refreshStats() {
        viewModelScope.launch {
            _stats.value = container.checkRank()
            _pending.value = container.pendingPoints()
            _celebrate.value = container.rankWatch.pendingCelebration()
            runCatching {
                val catalog = container.reference.catalog()
                val held = container.serverStanding.standing.value
                val visited = ir.metromax.online.CollectionRestore.visited(
                    container.history.visitedStations(),
                    held?.stations.orEmpty(),
                )
                val badges = ir.metromax.online.CollectionRestore.badges(
                    container.history.badges().keys,
                    held?.medals.orEmpty(),
                )
                val city = container.settings.city()
                _collections.value = withContext(Dispatchers.Default) {
                    Collections.of(
                        catalog,
                        visited,
                        badges,
                        city
                    )
                }
            }
        }
    }

    /** Await the local write before returning to the profile. */
    suspend fun savePersonalName(first: String, last: String) = session.savePersonalName(first, last)

    fun updateProfile(transform: (Profile) -> Profile) = session.updateProfile(transform)

    init {
        // A flag without its file (cleared data, a failed copy) must not count as a document handed in.
        viewModelScope.launch {
            val p = profile.first()
            val id = container.kyc.exists(KycDoc.ID_CARD)
            val lic = container.kyc.exists(KycDoc.LICENSE)
            if (p.idCardSubmitted != id || p.licenseSubmitted != lic) updateProfile {
                it.copy(
                    idCardSubmitted = id,
                    licenseSubmitted = lic
                )
            }
        }
    }

    /** Keeps the picked image (shrunk, private) and records that it was handed in; [onDone] says whether it worked. */
    fun submitDoc(doc: KycDoc, uri: Uri, onDone: (Boolean) -> Unit) {
        // Only a person who passed the first step may hand documents in.
        if (!profile.value.verified || (doc == KycDoc.LICENSE && !profile.value.idCardSubmitted)) return onDone(
            false
        )
        viewModelScope.launch {
            val ok = container.kyc.save(doc, uri)
            if (ok) updateProfile {
                if (doc == KycDoc.ID_CARD) it.copy(idCardSubmitted = true) else it.copy(
                    licenseSubmitted = true
                )
            }
            onDone(ok)
        }
    }

    /** Withdraws a document: the file is deleted. Without the card the licence goes too (it counts for nothing alone). */
    fun removeDoc(doc: KycDoc) {
        if (doc == KycDoc.ID_CARD) {
            container.kyc.deleteAll()
            updateProfile { it.copy(idCardSubmitted = false, licenseSubmitted = false) }
        } else {
            container.kyc.delete(doc)
            updateProfile { it.copy(licenseSubmitted = false) }
        }
    }

    /** Runs an account step; [onResult] gets what the server (or its absence) said. */
    fun account(
        step: suspend AccountService.() -> AccountResult,
        onResult: (AccountResult) -> Unit
    ) {
        viewModelScope.launch { onResult(container.account.step()) }
    }

    /** Admins only: turn Pro on for a month (or off) to test the Pro look before payments exist. */
    fun adminTogglePro() {
        if (!isAdmin.value) return
        updateProfile { p -> p.copy(proUntil = if (p.isPro()) 0 else System.currentTimeMillis() + 30L * 24 * 3600 * 1000) }
    }

    // --- Invites ---

    /** The server's code once the account is verified; until then the code made from this phone. */
    val inviteCode: StateFlow<String?> = combine(deviceId, standing, profile) { id, standing, profile ->
        standing?.inviteCode?.takeIf { profile.verified && it.isNotBlank() } ?: id?.let(Invites::codeFor)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Invite code from a link the app was opened with, to fill the field. */
    val pendingInvite = session.pendingInvite

    fun redeemInvite(code: String, onResult: (AccountResult) -> Unit) {
        if (!profile.value.verified) return onResult(AccountResult.Failed("unverified"))
        val c = code.trim().uppercase()
        if (!Invites.isCode(c) || c == inviteCode.value) return onResult(AccountResult.Failed("invalid"))
        updateProfile { it.copy(referredBy = c) }
        viewModelScope.launch { onResult(container.redeemInviteOnServer(c)) }
    }

    private val _exchangeNote = MutableStateFlow<Int?>(null)

    /** What the last exchange came to (a string), or null. */
    val exchangeNote: StateFlow<Int?> = _exchangeNote.asStateFlow()

    /**
     * Exchanges [PointsExchange.POINTS_PER_DAY] points for one day of Pro, on the server and from the points it confirmed,
     * so the Pro holds everywhere (signed by the server), not only on this phone.
     */
    fun exchangePointsForDay() {
        viewModelScope.launch { _exchangeNote.value = container.exchangePointsOnServer(days = 1) }
    }

    private val _board = MutableStateFlow<List<ir.metromax.online.BoardEntry>?>(null)

    /** Live top of the champions board from the server; null while not yet loaded or offline. */
    val board: StateFlow<List<ir.metromax.online.BoardEntry>?> = _board.asStateFlow()

    /** Loads the live board once the competition screen is open (verified people only). */
    fun refreshBoard() {
        viewModelScope.launch {
            _board.value = container.loadCompetitionBoard()
        }
    }

    private val _kycNote = MutableStateFlow<Int?>(null)

    /** What the last verification attempt came to (a string), or null. */
    val kycNote: StateFlow<Int?> = _kycNote.asStateFlow()
    private val _kycBusy = MutableStateFlow(false)
    val kycBusy: StateFlow<Boolean> = _kycBusy.asStateFlow()

    /** A subscription that is not a gift is running, as the server last said (verifying needs one: owner, Dec 2026). */
    val paidPro: StateFlow<Boolean> = container.serverStanding.standing.map { it?.paidPro == true }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            container.serverStanding.standing.value?.paidPro == true
        )

    /**
     * Verification step 1: [nationalId] and [mobile] kept in the profile, then checked against each other by Shahkar on
     * the server. Once verified they never change again (owner, Dec 2026).
     */
    fun verifyShahkar(nationalId: String, mobile: String) {
        if (_kycBusy.value || profile.value.verified) return
        updateProfile { it.copy(nationalId = nationalId, mobile = mobile) }
        _kycBusy.value = true
        viewModelScope.launch {
            _kycNote.value = container.verifyShahkar(nationalId, mobile)
            _kycBusy.value = false
        }
    }

    /** Buys or renews Pro (renewing while Pro is 10 % off). */
    fun buyPro(plan: ProPlan, onResult: (AccountResult) -> Unit) {
        val p = profile.value
        if (!p.copy(devLevel = "").verified) return onResult(AccountResult.Failed("unverified"))
        account({ buy(plan, renewal = p.isPro()) }) { r ->
            if (r == AccountResult.Ok) updateProfile {
                val leftover = ProPlans.applyCredit(
                    plan.price(renewal = p.isPro()),
                    it.inviteCreditDays
                ).second
                it.copy(
                    proUntil = ProPlans.extend(it.proUntil, plan.months),
                    inviteCreditDays = leftover
                )
            }
            onResult(r)
        }
    }
}
