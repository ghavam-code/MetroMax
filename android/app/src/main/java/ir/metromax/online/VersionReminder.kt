package ir.metromax.online

/** Compares the project's three numeric version components, including older two-digit patch numbers. */
object VersionReminder {
    private const val PARTS = 3

    private const val WIDTH = 3

    /** Fixed-width ASCII preserves component order across lexical comparisons. */
    fun code(version: String?): String? {
        val parts = version?.split('.') ?: return null
        if (parts.size != PARTS || parts.any { it.length !in 1..WIDTH || it.any { c -> c !in '0'..'9' } }) return null
        return parts.joinToString("") { it.padStart(WIDTH, '0') }
    }

    fun valid(value: String?): Boolean =
        value != null && value.length == PARTS * WIDTH && value.all { it in '0'..'9' }

    /** The RPC and cached legacy rows may use either of the two supported encodings. */
    fun accepts(value: String?): Boolean = valid(value) || code(value) != null

    fun below(installed: String, minimum: String?): Boolean {
        val current = code(installed) ?: return false
        val required = minimum?.takeIf(::valid) ?: code(minimum) ?: return false
        return current < required
    }

    fun display(code: String): String =
        if (valid(code)) code.chunked(WIDTH).joinToString(".") { it.toInt().toString() } else code
}
