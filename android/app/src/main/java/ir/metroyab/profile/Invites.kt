package ir.metroyab.profile

/**
 * Invites: everyone has a short code from their install id; a friend who signs up with it
 * and the inviter both get [REWARD_DAYS] of Pro (granted by the server, which can check the
 * new account is real). The link opens the app on `metroyab://invite/CODE`.
 */
object Invites {
    const val REWARD_DAYS = 30
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun codeFor(deviceId: String): String {
        var h = 1125899906842597L
        deviceId.forEach { h = 31 * h + it.code }
        return buildString { repeat(6) { append(ALPHABET[((h ushr (it * 5)) and 31).toInt() % ALPHABET.length]) } }
    }

    fun link(code: String) = "metroyab://invite/$code"

    fun isCode(text: String) = Regex("^[A-Z2-9]{6}$").matches(text.trim().uppercase())
}
