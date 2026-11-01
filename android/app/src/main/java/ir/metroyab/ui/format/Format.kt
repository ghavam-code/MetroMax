package ir.metroyab.ui.format

private const val PERSIAN = "۰۱۲۳۴۵۶۷۸۹"

fun persianDigits(value: Int): String = persianDigits(value.toString())

fun persianDigits(text: String): String = buildString(text.length) {
    for (c in text) append(if (c in '0'..'9') PERSIAN[c - '0'] else c)
}

/** "۸۵٪" */
fun percent(p: Double): String = persianDigits((p * 100).toInt().coerceIn(0, 100)) + "٪"
