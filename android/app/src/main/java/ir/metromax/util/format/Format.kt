package ir.metromax.util.format

import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import java.util.Locale

private const val PERSIAN = "۰۱۲۳۴۵۶۷۸۹"

fun persianDigits(value: Int): String = uiDigits(value)

fun persianDigits(text: String): String = uiDigits(text)

/** Always Persian glyphs, for parsers and tests that do not follow the UI language. */
fun persianGlyphs(text: String): String = buildString(text.length) {
    for (c in text) append(if (c in '0'..'9') PERSIAN[c - '0'] else c)
}

/** Digits for the current UI language: Persian glyphs in Persian, Latin in English. */
fun uiDigits(value: Int): String = uiDigits(value.toString())

fun uiDigits(text: String): String =
    if (AppLocale.current == AppLanguage.PERSIAN) persianGlyphs(text) else latinDigits(text)

fun latinDigits(text: String): String = buildString(text.length) {
    for (c in text) {
        append(
            when (c) {
                in '۰'..'۹' -> '0' + (c - '۰')
                in '٠'..'٩' -> '0' + (c - '٠')
                else -> c
            }
        )
    }
}

/** "۸۵٪" / "85%" */
fun percent(p: Double): String {
    val n = (p * 100).toInt().coerceIn(0, 100)
    return if (AppLocale.current == AppLanguage.PERSIAN) persianDigits(n) + "٪" else "$n%"
}

/** "۱۲۵٬۰۰۰" (a price in toman, with the Persian thousands separator) */
fun toman(price: Long): String {
    val grouped = "%,d".format(Locale.US, price)
    return if (AppLocale.current == AppLanguage.PERSIAN) persianDigits(grouped).replace(',', '٬')
    else grouped
}
