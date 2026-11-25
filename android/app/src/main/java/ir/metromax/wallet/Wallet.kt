package ir.metromax.wallet

import ir.metromax.profile.Validators

/*
 * The wallet: pay a street vendor or a shop by the seller's personal code (no bank card to
 * hand over or skim), top up metro / BRT cards, buy mobile credit and internet packages.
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

    private fun isBidiMark(c: Char) = c.code in 0x2066..0x2069 || c.code == 0x200E || c.code == 0x200F

    private fun checkDigit(body: String): Int {
        var sum = 0
        body.reversed().forEachIndexed { i, ch ->
            var d = ch - '0'
            if (i % 2 == 0) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return (10 - sum % 10) % 10
    }
}

enum class Operator(val title: String) { MCI("همراه اول"), IRANCELL("ایرانسل"), RIGHTEL("رایتل") }

object Operators {
    /** The operator of an Iranian mobile number from its prefix (numbers can be ported: user may change it). */
    fun of(mobile: String): Operator? {
        val n = Validators.normalizeMobile(mobile) ?: return null
        val p = n.substring(0, 4)
        return when {
            p.startsWith("091") || p == "0990" || p == "0991" || p == "0992" || p == "0993" || p == "0994" -> Operator.MCI
            p in setOf("0930", "0933", "0935", "0936", "0937", "0938", "0939", "0900", "0901", "0902", "0903", "0904", "0905", "0941") -> Operator.IRANCELL
            p in setOf("0920", "0921", "0922", "0923") -> Operator.RIGHTEL
            else -> null
        }
    }

    val topUpAmounts = listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L)
}

/** A metro / BRT card the user saved, with a nickname. */
data class TransitCard(val number: String, val nickname: String)

object TransitCards {
    /** Tehran's city cards carry a 16-digit number. */
    fun isValid(number: String) = Validators.latin(number).filter { it.isDigit() }.length == 16
    val amounts = listOf(50_000L, 100_000L, 200_000L, 500_000L)
}

data class Recipient(val code: String, val name: String, val verified: Boolean)

data class Transaction(val id: String, val at: Long, val title: String, val amount: Long, val incoming: Boolean)

data class InternetPackage(val id: String, val title: String, val days: Int, val megabytes: Int, val price: Long)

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
    suspend fun buyCredit(mobile: String, operator: Operator, amount: Long): WalletResult<Transaction>
    suspend fun packages(mobile: String, operator: Operator): WalletResult<List<InternetPackage>>
    suspend fun buyPackage(mobile: String, pkg: InternetPackage): WalletResult<Transaction>
}

class LocalWalletService : WalletService {
    override val online = false
    override suspend fun balance() = WalletResult.NeedsServer
    override suspend fun history() = WalletResult.NeedsServer
    override suspend fun topUp(amount: Long) = WalletResult.NeedsServer
    override suspend fun resolve(code: String) = WalletResult.NeedsServer
    override suspend fun pay(code: String, amount: Long, note: String) = WalletResult.NeedsServer
    override suspend fun chargeTransitCard(cardNumber: String, amount: Long) = WalletResult.NeedsServer
    override suspend fun buyCredit(mobile: String, operator: Operator, amount: Long) = WalletResult.NeedsServer
    override suspend fun packages(mobile: String, operator: Operator) = WalletResult.NeedsServer
    override suspend fun buyPackage(mobile: String, pkg: InternetPackage) = WalletResult.NeedsServer
}
