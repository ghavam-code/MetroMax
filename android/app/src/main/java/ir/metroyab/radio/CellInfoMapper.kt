package ir.metroyab.radio

import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import ir.metroyab.model.CellObservation
import ir.metroyab.model.Rat

/** Converts Android's per-RAT CellInfo classes into one [CellObservation] shape. */
object CellInfoMapper {

    fun map(info: CellInfo, slot: Int, fallbackMcc: String?, fallbackMnc: String?): CellObservation? {
        val raw = when (info) {
            is CellInfoLte -> {
                val id = info.cellIdentity
                val sig = info.cellSignalStrength
                Raw(Rat.LTE, id.mccString, id.mncString, id.tac.valid(), id.ci.valid()?.toLong(),
                    id.pci.valid(), id.earfcn.valid(), sig.rsrp.valid(), sig.rsrq.valid())
            }
            is CellInfoNr -> {
                val id = info.cellIdentity as CellIdentityNr
                val sig = info.cellSignalStrength as CellSignalStrengthNr
                Raw(Rat.NR, id.mccString, id.mncString, id.tac.valid(),
                    id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG && it > 0 },
                    id.pci.valid(), id.nrarfcn.valid(), sig.ssRsrp.valid(), sig.ssRsrq.valid())
            }
            is CellInfoWcdma -> {
                val id = info.cellIdentity
                Raw(Rat.WCDMA, id.mccString, id.mncString, id.lac.valid(), id.cid.valid()?.toLong(),
                    id.psc.valid(), id.uarfcn.valid(), info.cellSignalStrength.dbm.valid(), null)
            }
            is CellInfoGsm -> {
                val id = info.cellIdentity
                Raw(Rat.GSM, id.mccString, id.mncString, id.lac.valid(), id.cid.valid()?.toLong(),
                    id.bsic.valid(), id.arfcn.valid(), info.cellSignalStrength.dbm.valid(), null)
            }
            else -> return null
        }
        // Neighbour cells usually omit the operator; they belong to the SIM that heard them.
        val mcc = raw.mcc ?: fallbackMcc ?: return null
        val mnc = raw.mnc ?: fallbackMnc ?: return null
        if (raw.cid == null && (raw.pci == null || raw.arfcn == null)) return null
        return CellObservation(
            slot = slot, mcc = mcc, mnc = mnc, rat = raw.rat, registered = info.isRegistered,
            areaCode = raw.area, cid = raw.cid, pci = raw.pci, arfcn = raw.arfcn,
            // Some modems put ASU or garbage here (e.g. +13 for WCDMA neighbours).
            rsrp = raw.rsrp?.takeIf { it in SIGNAL_DBM_RANGE }, rsrq = raw.rsrq,
        )
    }

    private data class Raw(
        val rat: Rat, val mcc: String?, val mnc: String?, val area: Int?, val cid: Long?,
        val pci: Int?, val arfcn: Int?, val rsrp: Int?, val rsrq: Int?,
    )

    private fun Int.valid(): Int? = takeIf { it != CellInfo.UNAVAILABLE && it != Int.MIN_VALUE }

    private val SIGNAL_DBM_RANGE = -156..-31
}
