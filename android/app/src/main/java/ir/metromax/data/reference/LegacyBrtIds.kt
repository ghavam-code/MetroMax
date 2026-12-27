package ir.metromax.data.reference

/**
 * Retired BRT ids. A unique logical replacement is applied; a split without a confirmed
 * logical station stays unmapped so the old value is kept and the person can choose again.
 */
object LegacyBrtIds {
    data class Row(val oldId: Int, val newId: Int?, val status: String)

    @Volatile
    private var rows: Map<Int, Row> = emptyMap()

    /** True after a non-empty retired-id table is loaded; an empty map must not count as a finished migration. */
    fun installed(): Boolean = rows.isNotEmpty()

    fun install(text: String) {
        val parsed = LinkedHashMap<Int, Row>()
        val lines = text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) {
            rows = emptyMap()
            return
        }
        val header = lines.first().split(',').map { it.trim() }
        val old = header.indexOf("old_id")
        val neu = header.indexOf("new_id")
        val status = header.indexOf("status")
        if (old < 0 || neu < 0 || status < 0) {
            rows = emptyMap()
            return
        }
        for (line in lines.drop(1)) {
            val cells = line.split(',')
            if (cells.size <= maxOf(old, neu, status)) continue
            val oldId = cells[old].toIntOrNull() ?: continue
            val newId = cells[neu].toIntOrNull()
            parsed[oldId] = Row(oldId, newId, cells[status])
        }
        rows = parsed
    }

    /** Unique logical replacement, or null when the old id must stay until the person chooses. */
    fun mapped(id: Int): Int? {
        val row = rows[id] ?: return null
        return if (row.status == "logical") row.newId else null
    }

    fun migrate(ids: List<Int>): List<Int> = ids.map { mapped(it) ?: it }.distinct()

    /** The live station id for a stored value: the unique replacement, or the stored id itself. */
    fun currentId(id: Int): Int = mapped(id) ?: id
}
