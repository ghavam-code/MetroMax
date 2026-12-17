package ir.metromax.model

/** Radio access technology. Names match the export format and the reference DB. */
enum class Rat { LTE, NR, WCDMA, GSM }

/** Full identity of a serving cell. */
data class ServingKey(val mcc: String, val mnc: String, val rat: Rat, val cid: Long)

/** What a neighbour cell exposes: channel + physical id (not unique on its own). */
data class NeighborKey(val mcc: String, val mnc: String, val rat: Rat, val arfcn: Int, val pci: Int)

/**
 * One cell as seen by one SIM at one moment.
 * Field meaning per RAT: areaCode = TAC/LAC, cid = ECI/NCI/CID, pci = PCI/PSC/BSIC,
 * arfcn = EARFCN/NRARFCN/UARFCN/ARFCN, rsrp = RSRP/RSCP/RSSI (dBm).
 */
data class CellObservation(
    val slot: Int,
    val mcc: String,
    val mnc: String,
    val rat: Rat,
    val registered: Boolean,
    val areaCode: Int?,
    val cid: Long?,
    val pci: Int?,
    val arfcn: Int?,
    val rsrp: Int?,
    val rsrq: Int?,
    /** How old the modem's reading was when the scan took it (ms); null when unknown. Survey diagnostics retain it. */
    val ageMs: Long? = null,
    val rssi: Int? = null,
) {
    val servingKey: ServingKey?
        get() = if (registered && cid != null) ServingKey(mcc, mnc, rat, cid) else null

    val neighborKey: NeighborKey?
        get() = if (pci != null && arfcn != null) NeighborKey(mcc, mnc, rat, arfcn, pci) else null

    val operator: String get() = "$mcc-$mnc"
}

/** A SIM that is currently active. */
data class SimInfo(
    val slot: Int,
    val subscriptionId: Int,
    val mcc: String?,
    val mnc: String?,
    val name: String
)

/** Result of one scan over all active SIMs. */
data class RadioSnapshot(
    val timeMillis: Long,
    val sims: List<SimInfo>,
    val cells: List<CellObservation>,
) {
    val serving: List<CellObservation> get() = cells.filter { it.registered }
}
