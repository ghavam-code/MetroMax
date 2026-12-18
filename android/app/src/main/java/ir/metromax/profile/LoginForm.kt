package ir.metromax.profile

/** Canonicalize pasted Persian digits without treating ten-digit national IDs as short mobile numbers. */
internal object LoginForm {
    const val CODE_SECONDS = 300
    const val RESEND_SECONDS = 60
    private const val MIN_LENGTH = 6
    private const val MAX_BYTES = 72

    private const val MINUTE = 60
    private const val SECOND_MS = 1000L

    /** Round up while a code is still valid. Callers supply elapsed realtime, never wall time. */
    fun countdown(deadline: Long, now: Long): String {
        val seconds = ((deadline - now).coerceAtLeast(0) + SECOND_MS - 1) / SECOND_MS
        return (seconds / MINUTE).toString().padStart(2, '0') + ":" + (seconds % MINUTE).toString().padStart(2, '0')
    }

    fun identifier(value: String): String? {
        val digits = Validators.latin(value).filterNot { it.isWhitespace() || it == '-' || it.category == CharCategory.FORMAT }
        if (!digits.matches(Regex("[+]?[0-9]+"))) return null
        if (digits.length == 10 && Validators.nationalId(digits)) return digits
        return Validators.normalizeMobile(digits) ?: Validators.normalizeNationalId(digits)
            .takeIf { Validators.nationalId(it) }
    }

    fun password(value: String) = value.codePointCount(0, value.length) >= MIN_LENGTH &&
        value.toByteArray().size <= MAX_BYTES && value.isNotBlank() && 0.toChar() !in value
}
