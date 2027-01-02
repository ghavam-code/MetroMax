package ir.metromax.data.reference

import java.security.MessageDigest

/** Unmarked installations use Room 12. Keep that baseline fixed when the current schema changes. */
internal object ReferenceGeneration {
    const val LEGACY = 12
    const val SCHEMA = 12

    fun compatible(schema: Int) = schema == SCHEMA

    /** Compare loaded reference rows with a signed export without logging any individual cell. */
    fun fingerprint(rows: List<CellStationEntity>): String {
        val hash = MessageDigest.getInstance("SHA-256")
        val order = compareBy<CellStationEntity>({ it.mcc }, { it.mnc }, { it.rat }, { it.cid }, { it.stationId })
        for (r in rows.sortedWith(order)) {
            val line = "${r.mcc}|${r.mnc}|${r.rat}|${r.cid}|${r.stationId}|${r.p.toBits()}|" +
                "${r.samples}|${r.lineId}|${r.routeId}\n"
            hash.update(line.toByteArray())
        }
        return java.math.BigInteger(1, hash.digest()).toString(16).padStart(64, '0')
    }
}
