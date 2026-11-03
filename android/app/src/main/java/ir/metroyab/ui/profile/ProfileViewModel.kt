package ir.metroyab.ui.profile

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.profile.AccountResult
import ir.metroyab.profile.AccountService
import ir.metroyab.profile.Invites
import ir.metroyab.profile.ProPlan
import ir.metroyab.profile.ProPlans
import ir.metroyab.profile.Profile
import ir.metroyab.profile.RideStats
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The profile, identity, Pro, invites and the competition. */
class ProfileViewModel(application: Application) : MetroViewModel(application) {
    val accountOnline: Boolean get() = container.account.online

    private val _stats = MutableStateFlow(RideStats())
    val stats: StateFlow<RideStats> = _stats.asStateFlow()

    /** Recounts the competition points (rides, stations, data, notes, reviews, shops). */
    fun refreshStats() {
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            _stats.value = container.journal.rideStats().copy(
                reviews = container.shops.reviewsBy(me),
                shops = container.shops.approvedShopsOf(me),
                quizPoints = profile.value.quizPoints,
            )
        }
    }

    fun updateProfile(transform: (Profile) -> Profile) = session.updateProfile(transform)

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

    /** Buys or renews Pro (renewing while Pro is 10 % off); needs a verified identity. */
    fun buyPro(plan: ProPlan, onResult: (AccountResult) -> Unit) {
        val p = profile.value
        if (!p.verified) return onResult(AccountResult.Failed("unverified"))
        account({ buy(plan, renewal = p.isPro()) }) { r ->
            if (r == AccountResult.Ok) updateProfile { it.copy(proUntil = ProPlans.extend(it.proUntil, plan.months)) }
            onResult(r)
        }
    }
}
