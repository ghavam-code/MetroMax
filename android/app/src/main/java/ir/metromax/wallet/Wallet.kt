package ir.metromax.wallet

import ir.metromax.profile.Validators

/*
 * The wallet: pay a street vendor or a shop by the seller's personal code (no bank card to
 * hand over or skim) and top up the city ticket card (metro and BRT share it).
 * Money only moves on the server, through a licensed payment provider; until it exists
 * [LocalWalletService] answers "needs server" and the app never shows a made-up balance.
 */

/**
 * A person's numeric code: the user id, the same for their stall and their shop (it
 * belongs to the person, not the shop). 8 digits and a Luhn check digit, so a mistyped
 * digit never sends money to someone else.
 */
object UserCode {
    const val LENGTH = 9

    /** Placeholder from the install id until the server assigns the real user id. */
    fun forDevice(deviceId: String): String {
        var h = 0L
        deviceId.forEach { h = (h * 131 + it.code) % 90_000_000 }
        val body = (10_000_000 + h).toString()
        return body + checkDigit(body)
    }

    fun isValid(code: String): Boolean {
        // Spaces and direction marks (pasted from [pretty]) are not part of the code.
        val c = Validators.latin(code).filter { !it.isWhitespace() && !isBidiMark(it) }
        return c.length == LENGTH && c.all { it.isDigit() } && checkDigit(c.dropLast(1)) == c.last() - '0'
    }

    fun normalize(code: String) = Validators.latin(code).filter { it.isDigit() }

    /**
     * "123 456 789" for reading aloud at a stall, isolated left-to-right: inside Persian
     * text the groups would otherwise be shown in reverse order.
     */
    fun pretty(code: String) = LRI + code.chunked(3).joinToString(" ") + PDI

    // Isolates as code points: direction characters in source literals can hide code.
    private val LRI = Char(0x2066).toString()
    private val PDI = Char(0x2069).toString()

    private fun isBidiMark(c: Char) =
        c.code in 0x2066..0x2069 || c.code == 0x200E || c.code == 0x200F

    private fun checkDigit(body: String): Int {
        var sum = 0
        body.reversed().forEachIndexed { i, ch ->
            var d = ch - '0'
            if (i % 2 == 0) {
                d *= 2; if (d > 9) d -= 9
            }
            sum += d
        }
        return (10 - sum % 10) % 10
    }
}

/** A city ticket card (the same card pays the metro and the BRT) the user saved, with a nickname. */
data class TransitCard(val number: String, val nickname: String)

object TransitCards {
    /** Tehran's city cards carry a 16-digit number. */
    fun isValid(number: String) = Validators.latin(number).filter { it.isDigit() }.length == 16
    val amounts = listOf(50_000L, 100_000L, 200_000L, 500_000L)
}

data class Recipient(val code: String, val name: String, val verified: Boolean)

data class Transaction(
    val id: String,
    val at: Long,
    val title: String,
    val amount: Long,
    val incoming: Boolean
)

sealed interface WalletResult<out T> {
    data class Ok<T>(val value: T) : WalletResult<T>
    data object NeedsServer : WalletResult<Nothing>
    data class Failed(val reason: String) : WalletResult<Nothing>
}

interface WalletService {
    val online: Boolean
    suspend fun balance(): WalletResult<Long>
    suspend fun history(): WalletResult<List<Transaction>>

    /** Adds money through the payment gateway. */
    suspend fun topUp(amount: Long): WalletResult<Unit>

    /** Who owns [code] (shown before paying, so the payer sees the name). */
    suspend fun resolve(code: String): WalletResult<Recipient>
    suspend fun pay(code: String, amount: Long, note: String): WalletResult<Transaction>
    suspend fun chargeTransitCard(cardNumber: String, amount: Long): WalletResult<Transaction>
}

class LocalWalletService : WalletService {
    override val online = false
    override suspend fun balance() = WalletResult.NeedsServer
    override suspend fun history() = WalletResult.NeedsServer
    override suspend fun topUp(amount: Long) = WalletResult.NeedsServer
    override suspend fun resolve(code: String) = WalletResult.NeedsServer
    override suspend fun pay(code: String, amount: Long, note: String) = WalletResult.NeedsServer
    override suspend fun chargeTransitCard(cardNumber: String, amount: Long) =
        WalletResult.NeedsServer
}
