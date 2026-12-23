package ir.metromax.util.format

private const val FSI = '\u2068'
private const val PDI = '\u2069'

/** True when [text] contains a right-to-left letter, so an English sentence must isolate it. */
internal fun hasRtl(text: String): Boolean = text.any { ch ->
    val c = ch.code
    c in 0x0590..0x08FF || c in 0xFB1D..0xFDFF || c in 0xFE70..0xFEFF
}

/**
 * Keeps a mixed-direction name inside its own run, so a Persian station in an English sentence
 * cannot drag the following number or unit with it. Names that are already left-to-right stay as they are.
 */
fun bidiIsolate(text: String): String =
    if (text.isEmpty() || !hasRtl(text)) text else "$FSI$text$PDI"
