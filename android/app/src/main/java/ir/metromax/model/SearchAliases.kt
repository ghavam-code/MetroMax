package ir.metromax.model

/**
 * Extra search names for a station: former English labels and spellings.
 * They never replace the displayed name.
 */
object SearchAliases {
    /** Rows of `id,alias,...`; the header and blank aliases are skipped. */
    fun parse(text: String): Map<Int, List<String>> {
        val grouped = linkedMapOf<Int, MutableList<String>>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("id,")) continue
            val parts = line.split(',', limit = 3)
            if (parts.size < 2) continue
            val id = parts[0].trim().toIntOrNull() ?: continue
            val alias = parts[1].trim()
            if (alias.isEmpty()) continue
            grouped.getOrPut(id) { mutableListOf() }.add(alias)
        }
        return grouped.mapValues { it.value.distinct() }
    }
}
