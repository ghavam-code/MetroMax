package ir.metromax.ui.profile

import kotlinx.coroutines.flow.first
import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.profile.AccountResult
import ir.metromax.profile.AccountService
import ir.metromax.profile.Invites
import ir.metromax.profile.ProPlan
import ir.metromax.profile.ProPlans
import ir.metromax.profile.Profile
import ir.metromax.profile.RideStats
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import android.net.Uri
import ir.metromax.kyc.KycDoc
import ir.metromax.history.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metromax.profile.Points
import ir.metromax.profile.PointsExchange

/** The profile, identity, Pro, invites and the competition. */
class ProfileViewModel(application: Application) : MetroViewModel(application) {
    val accountOnline: Boolean get() = container.account.online

    private val _stats = MutableStateFlow(RideStats())
    val stats: StateFlow<RideStats> = _stats.asStateFlow()

    /** The station stamps and line medals of every city. */
    private val _collections = MutableStateFlow(Collections())
    val collections: StateFlow<Collections> = _collections.asStateFlow()

    /** A rank gained and not congratulated on the champions screen yet (its level), or null. */
    private val _celebrate = MutableStateFlow<Int?>(null)
    val celebrate: StateFlow<Int?> = _celebrate.asStateFlow()
    fun celebrated() { container.rankWatch.celebrated(); _celebrate.value = null }

    /** Recounts the competition points (rides, stations, data, notes, reviews, shops). */
    fun refreshStats() {
        viewModelScope.launch {
            _stats.value = container.checkRank()
            _celebrate.value = container.rankWatch.pendingCelebration()
            runCatching {
                val catalog = container.reference.catalog()
                val visited = container.history.visitedStations()
                val badges = container.history.badges().keys
                val city = container.settings.city()
                _collections.value = withContext(Dispatchers.Default) { Collections.of(catalog, visited, badges, city) }
            }
        }
    }

    fun updateProfile(transform: (Profile) -> Profile) = session.updateProfile(transform)

    init {
        // A flag without its file (cleared data, a failed copy) must not count as a document handed in.
        viewModelScope.launch {
            val p = profile.first()
            val id = container.kyc.exists(KycDoc.ID_CARD)
            val lic = container.kyc.exists(KycDoc.LICENSE)
            if (p.idCardSubmitted != id || p.licenseSubmitted != lic) updateProfile { it.copy(idCardSubmitted = id, licenseSubmitted = lic) }
        }
    }

    /** Keeps the picked image (shrunk, private) and records that it was handed in; [onDone] says whether it worked. */
    fun submitDoc(doc: KycDoc, uri: Uri, onDone: (Boolean) -> Unit) {
        // Only a person who passed the first step may hand documents in.
        if (!profile.value.verified || (doc == KycDoc.LICENSE && !profile.value.idCardSubmitted)) return onDone(false)
        viewModelScope.launch {
            val ok = container.kyc.save(doc, uri)
            if (ok) updateProfile { if (doc == KycDoc.ID_CARD) it.copy(idCardSubmitted = true) else it.copy(licenseSubmitted = true) }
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
    fun account(step: suspend AccountService.() -> AccountResult, onResult: (AccountResult) -> Unit) {
        viewModelScope.launch { onResult(container.account.step()) }
    }

    /** Admins only: turn Pro on for a month (or off) to test the Pro look before payments exist. */
    fun adminTogglePro() {
        if (!isAdmin.value) return
        updateProfile { p -> p.copy(proUntil = if (p.isPro()) 0 else System.currentTimeMillis() + 30L * 24 * 3600 * 1000) }
    }

    // --- Invites ---

    val inviteCode: StateFlow<String?> = deviceId.map { it?.let(Invites::codeFor) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Invite code from a link the app was opened with, to fill the field. */
    val pendingInvite = session.pendingInvite

    fun redeemInvite(code: String, onResult: (AccountResult) -> Unit) {
        if (!profile.value.verified) return onResult(AccountResult.Failed("unverified"))
        val c = code.trim().uppercase()
        if (!Invites.isCode(c) || c == inviteCode.value) return onResult(AccountResult.Failed("invalid"))
        updateProfile { it.copy(referredBy = c) }
        account({ redeemInvite(c) }, onResult)
    }

    /** Exchanges [PointsExchange.POINTS_PER_DAY] points for one day of Pro; false when the balance is short. */
    fun exchangePointsForDay(): Boolean {
        val earned = Points.of(stats.value)
        val now = System.currentTimeMillis()
        if (PointsExchange.exchangeDay(profile.value, earned, now) == null) return false
        // Applied to the stored profile, not this snapshot: an update in between (a reward, a mission) is kept.
        updateProfile { p -> PointsExchange.exchangeDay(p, earned, now) ?: p }
        return true
    }

    /** Buys or renews Pro (renewing while Pro is 10 % off); needs a verified identity. */
    fun buyPro(plan: ProPlan, onResult: (AccountResult) -> Unit) {
        val p = profile.value
        if (!p.verified) return onResult(AccountResult.Failed("unverified"))
        account({ buy(plan, renewal = p.isPro()) }) { r ->
            if (r == AccountResult.Ok) updateProfile {
                val leftover = ProPlans.applyCredit(plan.price(renewal = p.isPro()), it.inviteCreditDays).second
                it.copy(proUntil = ProPlans.extend(it.proUntil, plan.months), inviteCreditDays = leftover)
            }
            onResult(r)
        }
    }
}
