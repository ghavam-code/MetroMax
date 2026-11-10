package ir.metroyab.profile

/** Input checks for the profile: Iranian national code and mobile number. */
object Validators {
    /** Iranian national code: 10 digits with the official check digit. */
    fun nationalId(code: String): Boolean {
        val d = normalizeNationalId(code)
        if (d.length != 10 || d.any { !it.isDigit() } || d.all { it == d[0] }) return false
        val sum = (0 until 9).sumOf { (d[it] - '0') * (10 - it) }
        val r = sum % 11
        val check = d[9] - '0'
        return if (r < 2) check == r else check == 11 - r
    }

    /**
     * The national code as 10 digits: Persian digits made Latin, spaces, dashes and zero-width characters
     * removed, and a leading zero put back when it was dropped (a 9-digit paste, common for codes like 0013542419).
     */
    fun normalizeNationalId(code: String): String {
        val d = latin(code).filter { it.isDigit() }
        return if (d.length in 8..9) d.padStart(10, '0') else d
    }

    /** Iranian mobile: 09xxxxxxxxx (also accepts +98 / 0098 / 98 prefixes). */
    fun mobile(number: String): Boolean = normalizeMobile(number) != null

    fun normalizeMobile(number: String): String? {
        var n = latin(number).filter { it.isDigit() || it == '+' }
        n = when {
            n.startsWith("+98") -> "0" + n.drop(3)
            n.startsWith("0098") -> "0" + n.drop(4)
            n.startsWith("98") && n.length == 12 -> "0" + n.drop(2)
            n.startsWith("9") && n.length == 10 -> "0$n"
            else -> n
        }
        return n.takeIf { Regex("^09\\d{9}$").matches(it) }
    }

    fun latin(s: String) = s.map { ch ->
        when (ch) {
            in '۰'..'۹' -> '0' + (ch - '۰')
            in '٠'..'٩' -> '0' + (ch - '٠')
            else -> ch
        }
    }.joinToString("")
}
