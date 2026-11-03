package ir.metroyab.ui.wallet

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.ui.MetroViewModel
import ir.metroyab.wallet.TransitCard
import ir.metroyab.wallet.WalletResult
import ir.metroyab.wallet.WalletService
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The wallet: balance, payments by user code, metro / BRT cards and phone credit. */
class WalletViewModel(application: Application) : MetroViewModel(application) {
    private val cards = container.transitCards

    /** This person's numeric code (user id): customers pay them by it, at a stall or a shop. */
    val userCode: StateFlow<String?> = session.userCode
    val walletOnline: Boolean get() = container.wallet.online
    /** The balance is shown only after the phone's lock (see the wallet screen). */
    val balanceHidden = cards.balanceHidden
    fun setBalanceHidden(hidden: Boolean) { viewModelScope.launch { cards.setBalanceHidden(hidden) } }
    val transitCards = cards.cards

    fun <T> wallet(step: suspend WalletService.() -> WalletResult<T>, onResult: (WalletResult<T>) -> Unit) {
        viewModelScope.launch { onResult(container.wallet.step()) }
    }

    fun saveTransitCard(card: TransitCard) { viewModelScope.launch { cards.save(card) } }
    fun removeTransitCard(number: String) { viewModelScope.launch { cards.remove(number) } }
}
