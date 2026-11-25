package ir.metromax.profile

/**
 * Invites: everyone has a short code from their install id and a personal link. When someone signs up with it
 * and buys Pro, the inviter gets a discount of [InviteRewards.DISCOUNT_DAYS] days on their next subscription, points and
 * a notification (see [InviteRewards]; the server tells who signed up and who bought). The link opens the app on
 * `metromax://invite/CODE`.
 */
object Invites {
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun codeFor(deviceId: String): String {
        var h = 1125899906842597L
        deviceId.forEach { h = 31 * h + it.code }
        return buildString { repeat(6) { append(ALPHABET[((h ushr (it * 5)) and 31).toInt() % ALPHABET.length]) } }
    }

    fun link(code: String) = "metromax://invite/$code"

    fun isCode(text: String) = Regex("^[A-Z2-9]{6}$").matches(text.trim().uppercase())
}
