package ir.metromax.wallet

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.walletStore: DataStore<Preferences> by preferencesDataStore(
    name = "wallet",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

/** The user's saved metro / BRT cards (number and nickname), on this phone only. */
class TransitCardStore(private val context: Context) {
    private val key = stringSetPreferencesKey("transit_cards")
    private val hiddenKey = booleanPreferencesKey("balance_hidden")

    /** Hide the wallet balance (default); showing it again asks for the phone's lock. */
    val balanceHidden: Flow<Boolean> = context.walletStore.data.map { it[hiddenKey] ?: true }

    suspend fun setBalanceHidden(hidden: Boolean) =
        context.walletStore.edit { it[hiddenKey] = hidden }

    val cards: Flow<List<TransitCard>> = context.walletStore.data.map { p ->
        p[key].orEmpty().mapNotNull { e ->
            e.split('|', limit = 2).takeIf { it.size == 2 }?.let { TransitCard(it[0], it[1]) }
        }
            .sortedBy { it.nickname }
    }

    /** Card numbers are digits only (the saved entries are `number|nickname`). */
    suspend fun save(card: TransitCard) =
        if (card.number.isEmpty() || card.number.any { !it.isDigit() }) Unit else context.walletStore.edit { p ->
            p[key] = p[key].orEmpty().filterNot { it.startsWith(card.number + "|") }
                .toSet() + "${card.number}|${card.nickname.replace('|', ' ')}"
        }

    suspend fun remove(number: String) = context.walletStore.edit { p ->
        p[key] = p[key].orEmpty().filterNot { it.startsWith("$number|") }.toSet()
    }
}
