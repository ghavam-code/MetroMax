package ir.metromax.ui.wallet

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.missions.MissionKind
import ir.metromax.ui.MetroViewModel
import ir.metromax.wallet.TransitCard
import ir.metromax.wallet.WalletResult
import ir.metromax.wallet.WalletService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The wallet: balance, payments by user code, metro / BRT cards and phone credit. */
class WalletViewModel(application: Application) : MetroViewModel(application) {
    private val cards = container.transitCards

    /** The wallet discount (percent) of the shop or vendor whose code this is, 0 when none or not found. */
    suspend fun sellerDiscount(code: String): Int =
        maxOf(
            container.shops.discountOfCode(code) ?: 0,
            container.vendors.discountOfCode(code) ?: 0
        )

    /** This person's numeric code (user id): customers pay them by it, at a stall or a shop. */
    val userCode: StateFlow<String?> = session.userCode
    val walletOnline: Boolean get() = container.wallet.online
    val transitCards = cards.cards

    /** Counts the operations that went through: the balance shown is fetched again after each. */
    private val _balanceVersion = MutableStateFlow(0)
    val balanceVersion: StateFlow<Int> = _balanceVersion

    /** A read must not invalidate its own result or outlive the unlocked view. */
    suspend fun readBalance(): WalletResult<Long> = withContext(Dispatchers.IO) {
        container.wallet.balance()
    }

    fun <T> wallet(
        step: suspend WalletService.() -> WalletResult<T>,
        /** What a success counts for in the missions (a payment to a seller), if anything. */
        mission: MissionKind? = null,
        onResult: (WalletResult<T>) -> Unit,
    ) {
        viewModelScope.launch {
            val r = container.wallet.step()
            if (r is WalletResult.Ok) {
                _balanceVersion.value++
                mission?.let { container.missions.record(it, "wallet:${System.nanoTime()}") }
            }
            onResult(r)
        }
    }

    fun saveTransitCard(card: TransitCard) {
        viewModelScope.launch { cards.save(card) }
    }

    fun removeTransitCard(number: String) {
        viewModelScope.launch { cards.remove(number) }
    }
}
