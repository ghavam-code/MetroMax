package ir.metromax.radio

import android.os.Build
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import androidx.annotation.RequiresApi
import ir.metromax.model.CellObservation
import ir.metromax.model.Rat
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityWcdma

/**
 * Converts Android's per-RAT CellInfo classes into one [CellObservation] shape.
 *
 * Older Android reports less: before 7 there is no channel number (EARFCN/UARFCN/ARFCN, BSIC), before 8 no separate
 * RSRP/RSRQ (LTE's dBm is the RSRP there), before 9 the operator only as numbers, before 10 no 5G cells. A missing
 * value stays null; nothing is guessed.
 */
object CellInfoMapper {

    fun map(info: CellInfo, slot: Int, fallbackMcc: String?, fallbackMnc: String?): CellObservation? {
        val raw = raw(info) ?: return null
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

    /** The operator (MCC, MNC) a cell reports, or nulls. */
    fun operatorOf(info: CellInfo): Pair<String?, String?> = raw(info)?.let { it.mcc to it.mnc } ?: (null to null)

    private fun raw(info: CellInfo): Raw? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) return Nr.raw(info)
        return when (info) {
            is CellInfoLte -> {
                val id = info.cellIdentity
                val sig = info.cellSignalStrength
                val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                Raw(
                    Rat.LTE, mccOf(id), mncOf(id), id.tac.valid(), id.ci.valid()?.toLong(), id.pci.valid(),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) id.earfcn.valid() else null,
                    (if (modern) sig.rsrp else sig.dbm).valid(), if (modern) sig.rsrq.valid() else null,
                )
            }
            is CellInfoWcdma -> {
                val id = info.cellIdentity
                Raw(
                    Rat.WCDMA, mccOf(id), mncOf(id), id.lac.valid(), id.cid.valid()?.toLong(), id.psc.valid(),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) id.uarfcn.valid() else null,
                    info.cellSignalStrength.dbm.valid(), null,
                )
            }
            is CellInfoGsm -> {
                val id = info.cellIdentity
                val n = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                Raw(
                    Rat.GSM, mccOf(id), mncOf(id), id.lac.valid(), id.cid.valid()?.toLong(),
                    if (n) id.bsic.valid() else null, if (n) id.arfcn.valid() else null,
                    info.cellSignalStrength.dbm.valid(), null,
                )
            }
            else -> null
        }
    }

    // Android 9 gave the operator as strings (keeping a leading zero); before that only as numbers.
    @Suppress("DEPRECATION")
    private fun mccOf(id: CellIdentityLte) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString else id.mcc.code(3)
    @Suppress("DEPRECATION")
    private fun mncOf(id: CellIdentityLte) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString else id.mnc.code(2)
    @Suppress("DEPRECATION")
    private fun mccOf(id: CellIdentityWcdma) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString else id.mcc.code(3)
    @Suppress("DEPRECATION")
    private fun mncOf(id: CellIdentityWcdma) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString else id.mnc.code(2)
    @Suppress("DEPRECATION")
    private fun mccOf(id: CellIdentityGsm) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString else id.mcc.code(3)
    @Suppress("DEPRECATION")
    private fun mncOf(id: CellIdentityGsm) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString else id.mnc.code(2)

    /** 5G cells exist from Android 10 only; kept apart so older phones never load these classes. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private object Nr {
        fun raw(info: CellInfoNr): Raw {
            val id = info.cellIdentity as CellIdentityNr
            val sig = info.cellSignalStrength as CellSignalStrengthNr
            return Raw(
                Rat.NR, id.mccString, id.mncString, id.tac.valid(),
                id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG && it > 0 },
                id.pci.valid(), id.nrarfcn.valid(), sig.ssRsrp.valid(), sig.ssRsrq.valid(),
            )
        }
    }

    private data class Raw(
        val rat: Rat, val mcc: String?, val mnc: String?, val area: Int?, val cid: Long?,
        val pci: Int?, val arfcn: Int?, val rsrp: Int?, val rsrq: Int?,
    )

    private fun Int.valid(): Int? = takeIf { it != Int.MAX_VALUE && it != Int.MIN_VALUE }

    /** An operator number as its code with leading zeros ("11", "035"), or null when unknown. */
    internal fun Int.code(digits: Int): String? = valid()?.takeIf { it >= 0 }?.toString()?.padStart(digits, '0')

    private val SIGNAL_DBM_RANGE = -156..-31
}
