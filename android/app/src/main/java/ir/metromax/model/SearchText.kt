package ir.metromax.model

/**
 * Shared search key for Persian and English names: letters, yeh/kaf, spaces and digits become one
 * comparable form. Display names stay unchanged.
 */
object SearchText {
    private val arabicToPersian =
        mapOf('ي' to 'ی', 'ك' to 'ک', 'ة' to 'ه', 'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا')

    fun normalize(s: String): String = buildString {
        for (raw in s.lowercase()) {
            val c = digit(raw)
            when {
                c == '‌' || c.isWhitespace() || c == '-' || c == 'ـ' -> Unit
                c == '(' || c == ')' || c == '[' || c == ']' -> Unit
                else -> append(arabicToPersian[c] ?: c)
            }
        }
    }

    fun digit(c: Char): Char = when (c) {
        in '۰'..'۹' -> '0' + (c - '۰')
        in '٠'..'٩' -> '0' + (c - '٠')
        else -> c
    }
}
